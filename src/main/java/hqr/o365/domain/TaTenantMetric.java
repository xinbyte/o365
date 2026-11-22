package hqr.o365.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class TaTenantMetric {
    @Id
    private String tenantId;
    private int users;
    private int admins;
    private String primaryDomain;
    private int licenseUsed;
    private int licenseTotal;
    private int domainsVerified;
    private int domainsTotal;
    private int secretDays;
    private Boolean secretKnown;
    private String secretEndDate;
    private String status;
    private String lastSync;
    private String spo;

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public int getUsers() { return users; }
    public void setUsers(int users) { this.users = users; }
    public int getAdmins() { return admins; }
    public void setAdmins(int admins) { this.admins = admins; }
    public String getPrimaryDomain() { return primaryDomain; }
    public void setPrimaryDomain(String primaryDomain) { this.primaryDomain = primaryDomain; }
    public int getLicenseUsed() { return licenseUsed; }
    public void setLicenseUsed(int licenseUsed) { this.licenseUsed = licenseUsed; }
    public int getLicenseTotal() { return licenseTotal; }
    public void setLicenseTotal(int licenseTotal) { this.licenseTotal = licenseTotal; }
    public int getDomainsVerified() { return domainsVerified; }
    public void setDomainsVerified(int domainsVerified) { this.domainsVerified = domainsVerified; }
    public int getDomainsTotal() { return domainsTotal; }
    public void setDomainsTotal(int domainsTotal) { this.domainsTotal = domainsTotal; }
    public int getSecretDays() { return secretDays; }
    public void setSecretDays(int secretDays) { this.secretDays = secretDays; }
    public Boolean getSecretKnown() { return secretKnown; }
    public void setSecretKnown(Boolean secretKnown) { this.secretKnown = secretKnown; }
    public String getSecretEndDate() { return secretEndDate; }
    public void setSecretEndDate(String secretEndDate) { this.secretEndDate = secretEndDate; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getLastSync() { return lastSync; }
    public void setLastSync(String lastSync) { this.lastSync = lastSync; }
    public String getSpo() { return spo; }
    public void setSpo(String spo) { this.spo = spo; }
}
