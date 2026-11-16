package hqr.o365.api;

import java.util.Map;

/**
 * Per-tenant directory operations. The demo profile uses cached snapshots;
 * the default profile calls Microsoft Graph with the tenant's own credentials.
 */
public interface TenantDirectoryService {
    Map<String, Object> users(int seqNo, int page, int size, String q, String status, String role, String license);
    Map<String, Object> createUser(int seqNo, Map<String, Object> body);
    Map<String, Object> updateUser(int seqNo, String userId, Map<String, Object> body);
    void deleteUser(int seqNo, String userId);

    Map<String, Object> licenses(int seqNo);
    Map<String, Object> assignLicense(int seqNo, Map<String, Object> body);

    Map<String, Object> domains(int seqNo);
    Map<String, Object> addDomain(int seqNo, String domain);
    Map<String, Object> verifyDomain(int seqNo, String domain);
    void deleteDomain(int seqNo, String domain);

    Map<String, Object> privilegedUsers(int seqNo);
    Map<String, Object> refreshMetrics(int seqNo);
    Map<String, Object> applications(int seqNo);
    Map<String, Object> createApplication(int seqNo, Map<String, Object> body);
    void deleteApplication(int seqNo, String appId);
    void deleteApplicationSecret(int seqNo, String appId, String keyId);
    Map<String, Object> addSecret(int seqNo, String appId, Map<String, Object> body);
    Map<String, Object> rotateSecret(int seqNo, String appId);
}
