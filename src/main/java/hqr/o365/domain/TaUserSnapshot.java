package hqr.o365.domain;

import java.util.Date;
import javax.persistence.Entity;
import javax.persistence.Id;

@Entity
public class TaUserSnapshot {
    @Id
    private String snapshotId;
    private String tenantId;
    private String displayName;
    private String upn;
    private String status;
    private String licenses;
    private String role;
    private String location;
    private String lastSignIn;
    private Date created;

    public String getSnapshotId() { return snapshotId; }
    public void setSnapshotId(String snapshotId) { this.snapshotId = snapshotId; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getUpn() { return upn; }
    public void setUpn(String upn) { this.upn = upn; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getLicenses() { return licenses; }
    public void setLicenses(String licenses) { this.licenses = licenses; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getLastSignIn() { return lastSignIn; }
    public void setLastSignIn(String lastSignIn) { this.lastSignIn = lastSignIn; }
    public Date getCreated() { return created; }
    public void setCreated(Date created) { this.created = created; }
}
