package hqr.o365.domain;

import java.util.Date;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

@Entity
@Table(name = "ta_notification_read", indexes = {
        @Index(name = "idx_ta_notif_read_at", columnList = "readAt")
})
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
