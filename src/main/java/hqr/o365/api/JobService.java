package hqr.o365.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

import hqr.o365.dao.TaJobRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaJob;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.service.ScanAppStatusServiceForOne;

@Service
public class JobService {

    @Autowired private TaJobRepo repo;
    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private TenantDirectoryService directory;
    @Autowired private ScanAppStatusServiceForOne reportScan;
    @Autowired private AuditService audit;

    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final ExecutorService syncExecutor = Executors.newFixedThreadPool(4);
    private final Set<String> cancelRequests = ConcurrentHashMap.newKeySet();

    public TaJob submit(String type, String tenantId, Map<String, Object> payload) {
        TaJob job = new TaJob();
        job.setId(UUID.randomUUID().toString());
        job.setType(type);
        job.setTenantId(tenantId == null ? "" : tenantId);
        job.setStatus("QUEUED");
        job.setProgress(0);
        job.setTotal(count(payload));
        job.setPayload(JSON.toJSONString(payload == null ? Collections.emptyMap() : payload));
        job.setCreatedAt(new Date());
        repo.save(job);
        executor.submit(() -> execute(job.getId()));
        return job;
    }

    public TaJob retry(String id) {
        TaJob old = repo.findById(id).orElse(null);
        if (old == null || !isTerminal(old.getStatus())) return old;
        Map<String, Object> payload = parse(old.getPayload());
        return submit(old.getType(), old.getTenantId(), payload);
    }

    public boolean isTerminal(String status) {
        return "SUCCEEDED".equals(status) || "FAILED".equals(status)
                || "PARTIAL".equals(status) || "CANCELLED".equals(status);
    }

    public boolean cancel(String id) {
        TaJob job = repo.findById(id).orElse(null);
        if (job == null) return false;
        cancelRequests.add(id);
        if ("QUEUED".equals(job.getStatus())) {
            job.setStatus("CANCELLED");
            job.setFinishedAt(new Date());
            repo.save(job);
        }
        return true;
    }

    private void execute(String id) {
        TaJob job = repo.findById(id).orElse(null);
        if (job == null) return;
        if (cancelRequests.remove(id)) {
            job.setStatus("CANCELLED");
            job.setFinishedAt(new Date());
            repo.save(job);
            return;
        }
        job.setStatus("RUNNING");
        job.setStartedAt(new Date());
        repo.save(job);
        int succeeded = 0;
        int failed = 0;
        String error = "";
        try {
            Map<String, Object> payload = parse(job.getPayload());
            if ("user.delete".equals(job.getType())) {
                List<String> ids = list(payload.get("userIds"));
                job.setTotal(ids.size());
                int done = 0;
                for (String userId : ids) {
                    if (cancelRequests.contains(id)) break;
                    try {
                        directory.deleteUser(Integer.parseInt(job.getTenantId()), userId);
                        succeeded++;
                    } catch (Exception ex) {
                        failed++;
                        error = ex.getMessage();
                    }
                    done++;
                    job.setProgress(percent(done, ids.size()));
                    job.setSucceeded(succeeded);
                    job.setFailed(failed);
                    repo.save(job);
                }
            } else if ("license.assign".equals(job.getType())) {
                List<String> ids = list(payload.get("userIds"));
                List<String> add = list(payload.get("add"));
                List<String> remove = list(payload.get("remove"));
                job.setTotal(ids.size());
                int done = 0;
                for (String userId : ids) {
                    if (cancelRequests.contains(id)) break;
                    try {
                        Map<String, Object> body = new LinkedHashMap<String, Object>();
                        body.put("userId", userId);
                        body.put("add", add);
                        body.put("remove", remove);
                        directory.assignLicense(Integer.parseInt(job.getTenantId()), body);
                        succeeded++;
                    } catch (Exception ex) {
                        failed++;
                        error = ex.getMessage();
                    }
                    done++;
                    job.setProgress(percent(done, ids.size()));
                    job.setSucceeded(succeeded);
                    job.setFailed(failed);
                    repo.save(job);
                }
            } else if ("tenant.sync".equals(job.getType())) {
                List<Integer> seqNos = integers(payload.get("seqNos"));
                if (seqNos.isEmpty()) {
                    for (TaOfficeInfo tenant : tenantRepo.findAll()) {
                        if (!Boolean.TRUE.equals(tenant.getArchived())) seqNos.add(tenant.getSeqNo());
                    }
                }
                job.setTotal(seqNos.size());
                int done = 0;
                if (!seqNos.isEmpty()) {
                    // Each tenant has its own app credentials and token cache.
                    // Four tenants in flight keeps Graph work moving without
                    // exhausting the small H2 connection pool.
                    CompletionService<Integer> completion = new ExecutorCompletionService<Integer>(syncExecutor);
                    for (Integer seqNo : seqNos) {
                        completion.submit(() -> {
                            directory.refreshMetrics(seqNo);
                            return seqNo;
                        });
                    }
                    for (int i = 0; i < seqNos.size(); i++) {
                        if (cancelRequests.contains(id)) break;
                        try {
                            Future<Integer> finished = completion.take();
                            finished.get();
                            succeeded++;
                        } catch (Exception ex) {
                            failed++;
                            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                            error = cause.getMessage();
                        }
                        done++;
                        job.setProgress(percent(done, seqNos.size()));
                        job.setSucceeded(succeeded);
                        job.setFailed(failed);
                        repo.save(job);
                    }
                }
            } else if ("report.health".equals(job.getType())) {
                List<Integer> seqNos = integers(payload.get("seqNos"));
                if (seqNos.isEmpty()) {
                    for (TaOfficeInfo tenant : tenantRepo.findAll()) {
                        if (!Boolean.TRUE.equals(tenant.getArchived())) seqNos.add(tenant.getSeqNo());
                    }
                }
                job.setTotal(seqNos.size());
                int done = 0;
                for (Integer seqNo : seqNos) {
                    if (cancelRequests.contains(id)) break;
                    try {
                        reportScan.execute(String.valueOf(seqNo));
                        succeeded++;
                    } catch (Exception ex) {
                        failed++;
                        error = ex.getMessage();
                    }
                    done++;
                    job.setProgress(percent(done, seqNos.size()));
                    job.setSucceeded(succeeded);
                    job.setFailed(failed);
                    repo.save(job);
                }
            } else {
                failed = 1;
                error = "Unknown job type: " + job.getType();
            }
        } catch (Exception ex) {
            failed++;
            error = ex.getMessage();
        }
        boolean cancelled = cancelRequests.remove(id);
        job.setSucceeded(succeeded);
        job.setFailed(failed);
        job.setProgress(cancelled ? job.getProgress() : 100);
        job.setError(error == null ? "" : error);
        job.setResult("succeeded=" + succeeded + ", failed=" + failed);
        job.setFinishedAt(new Date());
        if (cancelled) job.setStatus("CANCELLED");
        else if (failed > 0 && succeeded > 0) job.setStatus("PARTIAL");
        else if (failed > 0) job.setStatus("FAILED");
        else job.setStatus("SUCCEEDED");
        repo.save(job);
        if ("FAILED".equals(job.getStatus())) {
            audit.failure(job.getTenantId(), "job." + job.getType(), job.getId(), job.getError());
        } else {
            audit.success(job.getTenantId(), "job." + job.getType(), job.getId(), job.getStatus());
        }
    }

    private int count(Map<String, Object> payload) {
        if (payload == null) return 1;
        List<String> ids = list(payload.get("userIds"));
        if (!ids.isEmpty()) return ids.size();
        List<Integer> seqNos = integers(payload.get("seqNos"));
        if (!seqNos.isEmpty()) return seqNos.size();
        return 1;
    }

    private int percent(int done, int total) {
        return total <= 0 ? 100 : Math.min(100, done * 100 / total);
    }

    private Map<String, Object> parse(String json) {
        if (json == null || json.isEmpty()) return new LinkedHashMap<String, Object>();
        JSONObject object = JSON.parseObject(json);
        return object == null ? new LinkedHashMap<String, Object>() : new LinkedHashMap<String, Object>(object);
    }

    private List<String> list(Object value) {
        List<String> result = new ArrayList<String>();
        if (value == null) return result;
        if (value instanceof Iterable) {
            for (Object item : (Iterable<?>) value) {
                if (item != null && !String.valueOf(item).isEmpty()) result.add(String.valueOf(item));
            }
        } else {
            for (String item : String.valueOf(value).split(",")) {
                if (!item.trim().isEmpty()) result.add(item.trim());
            }
        }
        return result;
    }

    private List<Integer> integers(Object value) {
        List<Integer> result = new ArrayList<Integer>();
        for (String item : list(value)) {
            try {
                result.add(Integer.parseInt(item));
            } catch (NumberFormatException ignored) {
                // skip invalid seqNo
            }
        }
        return result;
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
        syncExecutor.shutdownNow();
    }
}
