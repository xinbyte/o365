package hqr.o365.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import hqr.o365.dao.TaJobRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaJob;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphException;
import hqr.o365.service.ScanAppStatusServiceForOne;

@Service
public class JobService {

    private static final Logger log = LoggerFactory.getLogger(JobService.class);

    @Autowired private TaJobRepo repo;
    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private TenantDirectoryService directory;
    @Autowired private ScanAppStatusServiceForOne reportScan;
    @Autowired private AuditService audit;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ExecutorService executor = new ThreadPoolExecutor(
            2, 2, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<Runnable>(128),
            namedThreadFactory("o365-job-"));
    private final ExecutorService syncExecutor = new ThreadPoolExecutor(
            4, 4, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<Runnable>(256),
            namedThreadFactory("o365-sync-"));
    private final Set<String> cancelRequests = ConcurrentHashMap.newKeySet();

    private static ThreadFactory namedThreadFactory(String prefix) {
        AtomicInteger idx = new AtomicInteger(1);
        return r -> {
            Thread t = new Thread(r, prefix + idx.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
    }

    @PostConstruct
    public void recoverInterruptedJobs() {
        try {
            List<TaJob> all = repo.findAll();
            Date now = new Date();
            for (TaJob job : all) {
                if ("QUEUED".equals(job.getStatus()) || "RUNNING".equals(job.getStatus())) {
                    job.setStatus("FAILED");
                    job.setError("Interrupted by server restart");
                    job.setFinishedAt(now);
                    repo.save(job);
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to recover interrupted jobs on startup: {}", ex.getMessage());
        }
    }

    public TaJob submit(String type, String tenantId, Map<String, Object> payload) {
        TaJob job = new TaJob();
        job.setId(UUID.randomUUID().toString());
        job.setType(type);
        job.setTenantId(tenantId == null ? "" : tenantId);
        job.setStatus("QUEUED");
        job.setProgress(0);
        job.setTotal(count(payload));
        try {
            job.setPayload(objectMapper.writeValueAsString(payload == null ? Collections.emptyMap() : payload));
        } catch (Exception ex) {
            throw new GraphException(400, "INVALID_JOB_PAYLOAD", "Invalid job payload");
        }
        job.setCreatedAt(new Date());
        repo.save(job);
        try {
            executor.submit(() -> execute(job.getId()));
        } catch (RejectedExecutionException ex) {
            job.setStatus("FAILED");
            job.setError("Job queue is full; try again later");
            job.setFinishedAt(new Date());
            repo.save(job);
            throw new GraphException(429, "JOB_QUEUE_FULL", "Background job queue is full. Try again later.");
        }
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

    public synchronized boolean cancel(String id) {
        TaJob job = repo.findById(id).orElse(null);
        if (job == null || isTerminal(job.getStatus())) {
            return false;
        }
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
                    if (done % 5 == 0 || done == ids.size()) {
                        saveProgress(job, percent(done, ids.size()), succeeded, failed);
                    }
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
                    if (done % 5 == 0 || done == ids.size()) {
                        saveProgress(job, percent(done, ids.size()), succeeded, failed);
                    }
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
                    CompletionService<Integer> completion = new ExecutorCompletionService<Integer>(syncExecutor);
                    List<Future<Integer>> futures = new ArrayList<Future<Integer>>();
                    for (Integer seqNo : seqNos) {
                        futures.add(completion.submit(() -> {
                            directory.refreshMetrics(seqNo);
                            return seqNo;
                        }));
                    }
                    for (int i = 0; i < seqNos.size(); i++) {
                        if (cancelRequests.contains(id)) {
                            for (Future<Integer> f : futures) {
                                f.cancel(true);
                            }
                            break;
                        }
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
                        if (done % 5 == 0 || done == seqNos.size()) {
                            saveProgress(job, percent(done, seqNos.size()), succeeded, failed);
                        }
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
                    if (done % 5 == 0 || done == seqNos.size()) {
                        saveProgress(job, percent(done, seqNos.size()), succeeded, failed);
                    }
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
        job.setError(truncate(error, 4000));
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

    private void saveProgress(TaJob job, int progress, int succeeded, int failed) {
        job.setProgress(progress);
        job.setSucceeded(succeeded);
        job.setFailed(failed);
        repo.save(job);
    }

    private String truncate(String value, int maxLen) {
        if (value == null) return "";
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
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
        try {
            Map<String, Object> parsed = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            return parsed == null ? new LinkedHashMap<String, Object>() : new LinkedHashMap<String, Object>(parsed);
        } catch (Exception ex) {
            return new LinkedHashMap<String, Object>();
        }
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
