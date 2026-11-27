package hqr.o365.domain;

import java.util.Date;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

@Entity
@Table(
    name = "ta_tenant_metric_daily",
    indexes = {
        @Index(name = "idx_ta_metric_daily_tenant_date", columnList = "tenantId,snapshotDate"),
        @Index(name = "idx_ta_metric_daily_date", columnList = "snapshotDate")
    }
)
public class TaTenantMetricDaily {
    @Id
    private String id;

    private String tenantId;
    private String snapshotDate;
    private int users;
    private int admins;
    private int licenseUsed;
    private int licenseTotal;
    private int domainsVerified;
    private int domainsTotal;

    @Temporal(TemporalType.TIMESTAMP)
    private Date createdAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getSnapshotDate() { return snapshotDate; }
    public void setSnapshotDate(String snapshotDate) { this.snapshotDate = snapshotDate; }
    public int getUsers() { return users; }
    public void setUsers(int users) { this.users = users; }
    public int getAdmins() { return admins; }
    public void setAdmins(int admins) { this.admins = admins; }
    public int getLicenseUsed() { return licenseUsed; }
    public void setLicenseUsed(int licenseUsed) { this.licenseUsed = licenseUsed; }
    public int getLicenseTotal() { return licenseTotal; }
    public void setLicenseTotal(int licenseTotal) { this.licenseTotal = licenseTotal; }
    public int getDomainsVerified() { return domainsVerified; }
    public void setDomainsVerified(int domainsVerified) { this.domainsVerified = domainsVerified; }
    public int getDomainsTotal() { return domainsTotal; }
    public void setDomainsTotal(int domainsTotal) { this.domainsTotal = domainsTotal; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
}
