package com.serv.database.entities;

import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

/**
 * A city alert email sent to a visitor about a profile: at most one per visitor and profile over
 * CityAlertService.SAME_PROFILE_PAUSE, and a daily cap per visitor. Old rows are purged when new ones are written
 * (nothing is scheduled). Deleting either account deletes them.
 */
@Entity
@Getter
@NoArgsConstructor
@Table(name = TableNames.CITY_ALERTS_SENT, indexes = {
        @Index(name = "idx_city_alert_client", columnList = "client_id, sent_at")
})
public class CityAlertSent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Client client;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "worker_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Worker worker;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    public CityAlertSent(Client client, Worker worker, Instant sentAt) {
        this.client = client;
        this.worker = worker;
        this.sentAt = sentAt;
    }
}
