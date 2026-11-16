package hqr.o365.domain;

import java.util.Date;

import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.persistence.Temporal;
import javax.persistence.TemporalType;

@Entity
@Table(name = "ta_notification_read")
public class TaNotificationRead {
    @Id
    private String id;

    @Temporal(TemporalType.TIMESTAMP)
    private Date readAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public Date getReadAt() { return readAt; }
    public void setReadAt(Date readAt) { this.readAt = readAt; }
}
