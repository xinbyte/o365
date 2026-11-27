package hqr.o365.domain;

import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

import hqr.o365.config.EncryptedStringConverter;

@Entity
@Table(
	name = "ta_office_info",
	indexes = {
		@Index(name = "idx_ta_office_tenant_id", columnList = "tenantId"),
		@Index(name = "idx_ta_office_selected", columnList = "selected"),
		@Index(name = "idx_ta_office_archived", columnList = "archived")
	}
)
public class TaOfficeInfo {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private int seqNo;
	private String userId;
	@Column(length = 1024)
	@Convert(converter = EncryptedStringConverter.class)
	private String passwd;
	private String tenantId;
	private String appId;
	private String maskAppId="*****";
	@Column(length = 1024)
	@Convert(converter = EncryptedStringConverter.class)
	private String secretId;
	private String maskSecretId="*****";
	@Column(length = 2000)
	private String licenseUsageSkuIds;
	private String remarks;
	private Date createDt;
	private String lastUpdateId;
	private Date lastUpdateDt;
	private String selected = "否";
	private Boolean archived = Boolean.FALSE;
	@Temporal(TemporalType.TIMESTAMP)
	private Date archivedAt;
	public int getSeqNo() {
		return seqNo;
	}
	public void setSeqNo(int seqNo) {
		this.seqNo = seqNo;
	}
	public String getUserId() {
		return userId;
	}
	public void setUserId(String userId) {
		this.userId = userId;
	}
	public String getPasswd() {
		return passwd;
	}
	public void setPasswd(String passwd) {
		this.passwd = passwd;
	}
	public String getTenantId() {
		return tenantId;
	}
	public void setTenantId(String tenantId) {
		this.tenantId = tenantId;
	}
	public String getAppId() {
		return appId;
	}
	public void setAppId(String appId) {
		this.appId = appId;
	}
	public String getSecretId() {
		return secretId;
	}
	public void setSecretId(String secretId) {
		this.secretId = secretId;
	}
	public String getLastUpdateId() {
		return lastUpdateId;
	}
	public void setLastUpdateId(String lastUpdateId) {
		this.lastUpdateId = lastUpdateId;
	}
	public Date getLastUpdateDt() {
		return lastUpdateDt;
	}
	public void setLastUpdateDt(Date lastUpdateDt) {
		this.lastUpdateDt = lastUpdateDt;
	}
	public String getRemarks() {
		return remarks;
	}
	public void setRemarks(String remarks) {
		this.remarks = remarks;
	}
	public Date getCreateDt() {
		return createDt;
	}
	public void setCreateDt(Date createDt) {
		this.createDt = createDt;
	}
	public String getSelected() {
		return selected;
	}
	public void setSelected(String selected) {
		this.selected = selected;
	}
	public String getMaskAppId() {
		return maskAppId;
	}
	public void setMaskAppId(String maskAppId) {
		this.maskAppId = maskAppId;
	}
	public String getMaskSecretId() {
		return maskSecretId;
	}
	public void setMaskSecretId(String maskSecretId) {
		this.maskSecretId = maskSecretId;
	}
	public String getLicenseUsageSkuIds() {
		return licenseUsageSkuIds;
	}
	public void setLicenseUsageSkuIds(String licenseUsageSkuIds) {
		this.licenseUsageSkuIds = licenseUsageSkuIds;
	}
	public Boolean getArchived() {
		return archived;
	}
	public void setArchived(Boolean archived) {
		this.archived = archived;
	}
	public Date getArchivedAt() {
		return archivedAt;
	}
	public void setArchivedAt(Date archivedAt) {
		this.archivedAt = archivedAt;
	}
}
