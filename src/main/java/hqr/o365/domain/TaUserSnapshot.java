package hqr.o365.domain;

import java.util.Date;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(indexes = {
        @Index(name = "idx_ta_user_snapshot_tenant_name", columnList = "tenantId,displayName")
})
public class TaUserSnapshot {
    @Id
    private String snapshotId;
    private String tenantId;
    private String displayName;
    private String givenName;
    private String surname;
    private String upn;
    private String status;
    private String licenses;
    private String role;
    private String location;
    private String jobTitle;
    private String department;
    private String officeLocation;
    private String mobilePhone;
    private String businessPhones;
    private String mail;
    private String preferredLanguage;
    private String city;
    private String state;
    private String country;
    private String postalCode;
    private String streetAddress;
    private String companyName;
    private String employeeId;
    private String employeeType;
    private String userType;
    private String lastSignIn;
    private Date created;

    public String getSnapshotId() { return snapshotId; }
    public void setSnapshotId(String snapshotId) { this.snapshotId = snapshotId; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getGivenName() { return givenName; }
    public void setGivenName(String givenName) { this.givenName = givenName; }
    public String getSurname() { return surname; }
    public void setSurname(String surname) { this.surname = surname; }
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
    public String getJobTitle() { return jobTitle; }
    public void setJobTitle(String jobTitle) { this.jobTitle = jobTitle; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getOfficeLocation() { return officeLocation; }
    public void setOfficeLocation(String officeLocation) { this.officeLocation = officeLocation; }
    public String getMobilePhone() { return mobilePhone; }
    public void setMobilePhone(String mobilePhone) { this.mobilePhone = mobilePhone; }
    public String getBusinessPhones() { return businessPhones; }
    public void setBusinessPhones(String businessPhones) { this.businessPhones = businessPhones; }
    public String getMail() { return mail; }
    public void setMail(String mail) { this.mail = mail; }
    public String getPreferredLanguage() { return preferredLanguage; }
    public void setPreferredLanguage(String preferredLanguage) { this.preferredLanguage = preferredLanguage; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; }
    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }
    public String getPostalCode() { return postalCode; }
    public void setPostalCode(String postalCode) { this.postalCode = postalCode; }
    public String getStreetAddress() { return streetAddress; }
    public void setStreetAddress(String streetAddress) { this.streetAddress = streetAddress; }
    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }
    public String getEmployeeType() { return employeeType; }
    public void setEmployeeType(String employeeType) { this.employeeType = employeeType; }
    public String getUserType() { return userType; }
    public void setUserType(String userType) { this.userType = userType; }
    public String getLastSignIn() { return lastSignIn; }
    public void setLastSignIn(String lastSignIn) { this.lastSignIn = lastSignIn; }
    public Date getCreated() { return created; }
    public void setCreated(Date created) { this.created = created; }
}
