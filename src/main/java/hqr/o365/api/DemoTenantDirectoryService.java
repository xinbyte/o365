package hqr.o365.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.dao.TaUserSnapshotRepo;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.domain.TaUserSnapshot;
import hqr.o365.graph.GraphException;

@Service
@Profile("demo")
public class DemoTenantDirectoryService implements TenantDirectoryService {

    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private TaUserSnapshotRepo snapshotRepo;

    private static final String[] COLORS = {"#0F6CBD", "#8764B8", "#C50F1F", "#038387", "#107C10", "#F7630C"};

    @Override
    public Map<String, Object> users(int seqNo, int page, int size, String q, String status, String role, String license) {
        TaOfficeInfo tenant = tenant(seqNo);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaUserSnapshot user : snapshotRepo.findByTenantIdOrderByDisplayNameAsc(tenant.getTenantId())) {
            if (q != null && !q.isEmpty()) {
                String needle = q.toLowerCase();
                if (!user.getDisplayName().toLowerCase().contains(needle) && !user.getUpn().toLowerCase().contains(needle)) continue;
            }
            if (status != null && !status.isEmpty() && !"all".equalsIgnoreCase(status)
                    && !status.equalsIgnoreCase(user.getStatus())) continue;
            Map<String, Object> dto = userDto(seqNo, user);
            if (role != null && !role.isEmpty() && !"all".equalsIgnoreCase(role)) {
                boolean match = false;
                for (String item : String.valueOf(dto.get("role")).split(",")) {
                    if (item.trim().equalsIgnoreCase(role.trim())) { match = true; break; }
                }
                if (!match) continue;
            }
            if (license != null && !license.isEmpty() && !"all".equalsIgnoreCase(license)) {
                boolean match = false;
                Object ids = dto.get("licenseIds");
                if (ids instanceof List) {
                    for (Object id : (List<?>) ids) {
                        if (license.equalsIgnoreCase(String.valueOf(id))) { match = true; break; }
                    }
                }
                if (!match) {
                    Object names = dto.get("licenses");
                    if (names instanceof List) {
                        for (Object name : (List<?>) names) {
                            if (license.equalsIgnoreCase(String.valueOf(name))) { match = true; break; }
                        }
                    }
                }
                if (!match) continue;
            }
            rows.add(dto);
        }
        int total = rows.size();
        int from = Math.max(0, (Math.max(1, page) - 1) * Math.max(1, size));
        int to = Math.min(total, from + Math.max(1, size));
        List<Map<String, Object>> pageRows = from >= total ? new ArrayList<Map<String, Object>>() : new ArrayList<Map<String, Object>>(rows.subList(from, to));
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", total);
        meta.put("page", page);
        meta.put("size", size);
        return envelope(pageRows, meta);
    }

    @Override
    public Map<String, Object> createUser(int seqNo, Map<String, Object> body) {
        TaOfficeInfo tenant = tenant(seqNo);
        String name = string(body.get("name"));
        String upn = string(body.get("upn"));
        if (name.isEmpty() || upn.isEmpty()) throw new GraphException(400, "INVALID_USER", "name and upn are required");
        TaUserSnapshot user = new TaUserSnapshot();
        user.setSnapshotId(seqNo + "-" + System.currentTimeMillis());
        user.setTenantId(tenant.getTenantId());
        user.setDisplayName(name);
        user.setUpn(upn);
        user.setStatus(string(body.get("status"), "Enabled"));
        user.setLicenses(string(body.get("licenses")));
        user.setRole(string(body.get("role"), "—"));
        user.setLocation(string(body.get("location"), "US"));
        user.setLastSignIn("Never");
        user.setCreated(new java.util.Date());
        snapshotRepo.save(user);
        return Collections.singletonMap("data", userDto(seqNo, user));
    }

    @Override
    public Map<String, Object> updateUser(int seqNo, String userId, Map<String, Object> body) {
        TaOfficeInfo tenant = tenant(seqNo);
        Optional<TaUserSnapshot> opt = snapshotRepo.findById(userId);
        if (!opt.isPresent() || !tenant.getTenantId().equals(opt.get().getTenantId())) {
            throw new GraphException(404, "USER_NOT_FOUND", "User not found");
        }
        TaUserSnapshot user = opt.get();
        if (body.get("status") != null) user.setStatus(string(body.get("status")));
        if (body.get("role") != null) user.setRole(string(body.get("role")));
        if (body.containsKey("displayName")) user.setDisplayName(string(body.get("displayName")));
        if (body.containsKey("givenName")) user.setGivenName(string(body.get("givenName")));
        if (body.containsKey("surname")) user.setSurname(string(body.get("surname")));
        if (body.containsKey("jobTitle")) user.setJobTitle(string(body.get("jobTitle")));
        if (body.containsKey("department")) user.setDepartment(string(body.get("department")));
        if (body.containsKey("officeLocation")) user.setOfficeLocation(string(body.get("officeLocation")));
        if (body.containsKey("mobilePhone")) user.setMobilePhone(string(body.get("mobilePhone")));
        if (body.containsKey("businessPhones")) user.setBusinessPhones(joinPhones(body.get("businessPhones")));
        if (body.containsKey("location")) user.setLocation(string(body.get("location")));
        if (body.containsKey("preferredLanguage")) user.setPreferredLanguage(string(body.get("preferredLanguage")));
        if (body.containsKey("city")) user.setCity(string(body.get("city")));
        if (body.containsKey("state")) user.setState(string(body.get("state")));
        if (body.containsKey("country")) user.setCountry(string(body.get("country")));
        if (body.containsKey("postalCode")) user.setPostalCode(string(body.get("postalCode")));
        if (body.containsKey("streetAddress")) user.setStreetAddress(string(body.get("streetAddress")));
        if (body.containsKey("companyName")) user.setCompanyName(string(body.get("companyName")));
        if (body.containsKey("employeeId")) user.setEmployeeId(string(body.get("employeeId")));
        if (body.containsKey("employeeType")) user.setEmployeeType(string(body.get("employeeType")));
        snapshotRepo.save(user);
        return Collections.singletonMap("data", userDto(seqNo, user));
    }

    @Override
    public void deleteUser(int seqNo, String userId) {
        TaOfficeInfo tenant = tenant(seqNo);
        Optional<TaUserSnapshot> opt = snapshotRepo.findById(userId);
        if (!opt.isPresent() || !tenant.getTenantId().equals(opt.get().getTenantId())) {
            throw new GraphException(404, "USER_NOT_FOUND", "User not found");
        }
        snapshotRepo.delete(opt.get());
    }

    @Override
    public Map<String, Object> licenses(int seqNo) {
        tenant(seqNo);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        rows.add(license("demo-e3", "E3", 100, 82));
        rows.add(license("demo-e5", "E5", 40, 31));
        rows.add(license("demo-a3", "A3", 25, 12));
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", rows.size());
        return envelope(rows, meta);
    }

    private Map<String, Object> license(String id, String name, int total, int assigned) {
        Map<String, Object> dto = new LinkedHashMap<String, Object>();
        dto.put("id", id);
        dto.put("skuId", id);
        dto.put("name", name);
        dto.put("skuPartNumber", name);
        dto.put("status", "Enabled");
        dto.put("total", total);
        dto.put("assigned", assigned);
        dto.put("available", total - assigned);
        return dto;
    }

    @Override
    public Map<String, Object> assignLicense(int seqNo, Map<String, Object> body) {
        throw new GraphException(501, "DEMO_MODE", "License assignment is disabled in demo mode");
    }

    @Override
    public Map<String, Object> domains(int seqNo) {
        tenant(seqNo);
        return envelope(new ArrayList<Map<String, Object>>(), Collections.<String, Object>singletonMap("total", 0));
    }

    @Override
    public Map<String, Object> addDomain(int seqNo, String domain) {
        throw new GraphException(501, "DEMO_MODE", "Domain operations are disabled in demo mode");
    }

    @Override
    public Map<String, Object> verifyDomain(int seqNo, String domain) {
        throw new GraphException(501, "DEMO_MODE", "Domain operations are disabled in demo mode");
    }

    @Override
    public void deleteDomain(int seqNo, String domain) {
        throw new GraphException(501, "DEMO_MODE", "Domain operations are disabled in demo mode");
    }

    @Override
    public Map<String, Object> privilegedUsers(int seqNo) {
        tenant(seqNo);
        return envelope(new ArrayList<Map<String, Object>>(), Collections.<String, Object>singletonMap("total", 0));
    }

    @Override
    public Map<String, Object> refreshMetrics(int seqNo) {
        tenant(seqNo);
        throw new GraphException(501, "DEMO_MODE", "Live Graph sync is disabled in demo mode");
    }

    @Override
    public Map<String, Object> applications(int seqNo) {
        tenant(seqNo);
        return envelope(new ArrayList<Map<String, Object>>(), Collections.<String, Object>singletonMap("total", 0));
    }

    @Override
    public Map<String, Object> createApplication(int seqNo, Map<String, Object> body) {
        tenant(seqNo);
        throw new GraphException(501, "DEMO_MODE", "Application creation is disabled in demo mode");
    }

    @Override
    public void deleteApplication(int seqNo, String appId) {
        tenant(seqNo);
        throw new GraphException(501, "DEMO_MODE", "Application deletion is disabled in demo mode");
    }

    @Override
    public void deleteApplicationSecret(int seqNo, String appId, String keyId) {
        tenant(seqNo);
        throw new GraphException(501, "DEMO_MODE", "Application secret deletion is disabled in demo mode");
    }

    @Override
    public Map<String, Object> addSecret(int seqNo, String appId, Map<String, Object> body) {
        tenant(seqNo);
        throw new GraphException(501, "DEMO_MODE", "Adding a client secret is disabled in demo mode");
    }

    @Override
    public Map<String, Object> rotateSecret(int seqNo, String appId) {
        tenant(seqNo);
        throw new GraphException(501, "DEMO_MODE", "Secret rotation is disabled in demo mode");
    }

    private TaOfficeInfo tenant(int seqNo) {
        Optional<TaOfficeInfo> opt = tenantRepo.findById(seqNo);
        if (!opt.isPresent()) throw new GraphException(404, "TENANT_NOT_FOUND", "Tenant not found");
        return opt.get();
    }

    private Map<String, Object> userDto(int seqNo, TaUserSnapshot user) {
        Map<String, Object> dto = new LinkedHashMap<String, Object>();
        dto.put("id", user.getSnapshotId());
        dto.put("tenantId", String.valueOf(seqNo));
        dto.put("name", user.getDisplayName());
        dto.put("upn", user.getUpn());
        dto.put("status", user.getStatus());
        List<String> licenseNames = new ArrayList<String>();
        List<String> licenseIds = new ArrayList<String>();
        if (user.getLicenses() != null && !user.getLicenses().isEmpty()) {
            for (String id : user.getLicenses().split(",")) {
                if (id.isEmpty()) continue;
                licenseIds.add(id);
                if ("demo-e3".equals(id)) licenseNames.add("E3");
                else if ("demo-e5".equals(id)) licenseNames.add("E5");
                else if ("demo-a3".equals(id)) licenseNames.add("A3");
                else licenseNames.add(id);
            }
        }
        dto.put("licenses", licenseNames);
        dto.put("licenseIds", licenseIds);
        dto.put("role", user.getRole() == null ? "—" : user.getRole());
        dto.put("location", user.getLocation());
        dto.put("givenName", user.getGivenName());
        dto.put("surname", user.getSurname());
        dto.put("jobTitle", user.getJobTitle());
        dto.put("department", user.getDepartment());
        dto.put("officeLocation", user.getOfficeLocation());
        dto.put("mobilePhone", user.getMobilePhone());
        dto.put("mail", user.getMail());
        dto.put("preferredLanguage", user.getPreferredLanguage());
        dto.put("city", user.getCity());
        dto.put("state", user.getState());
        dto.put("country", user.getCountry());
        dto.put("postalCode", user.getPostalCode());
        dto.put("streetAddress", user.getStreetAddress());
        dto.put("companyName", user.getCompanyName());
        dto.put("employeeId", user.getEmployeeId());
        dto.put("employeeType", user.getEmployeeType());
        dto.put("userType", user.getUserType());
        List<String> businessPhones = new ArrayList<String>();
        if (user.getBusinessPhones() != null && !user.getBusinessPhones().isEmpty()) {
            for (String phone : user.getBusinessPhones().split(",")) {
                if (!phone.trim().isEmpty()) businessPhones.add(phone.trim());
            }
        }
        dto.put("businessPhones", businessPhones);
        dto.put("lastSignIn", user.getLastSignIn());
        dto.put("created", user.getCreated());
        dto.put("initials", initials(user.getDisplayName() == null ? "User" : user.getDisplayName()));
        dto.put("color", COLORS[Math.abs(user.getSnapshotId().hashCode()) % COLORS.length]);
        return dto;
    }

    private String initials(String name) {
        String[] parts = name.trim().split("\\s+");
        String result = parts.length > 0 ? parts[0].substring(0, 1) : "T";
        if (parts.length > 1) result += parts[1].substring(0, 1);
        return result.toUpperCase();
    }

    private Map<String, Object> envelope(List<Map<String, Object>> rows, Map<String, Object> meta) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("data", rows);
        body.put("meta", meta);
        return body;
    }

    private String joinPhones(Object value) {
        if (value instanceof List) {
            StringBuilder builder = new StringBuilder();
            for (Object item : (List<?>) value) {
                String phone = string(item).trim();
                if (phone.isEmpty()) continue;
                if (builder.length() > 0) builder.append(',');
                builder.append(phone);
            }
            return builder.toString();
        }
        return string(value);
    }

    private String string(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String string(Object value, String fallback) {
        String result = string(value);
        return result.isEmpty() ? fallback : result;
    }
}
