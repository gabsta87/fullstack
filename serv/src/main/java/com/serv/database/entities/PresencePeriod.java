package com.serv.database.entities;

import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.LocalDate;

/**
 * Days an advertiser expects to be in a city (a stay, both days included). Only a forecast shown on the profile,
 * never a booking: the advertiser changes it whenever they want. While a stay is under way, the gallery shows the
 * advertiser in its city (see {@link Worker#getShownZone()}).
 */
@Data
@Entity
@NoArgsConstructor
@Table(name = TableNames.PRESENCE_PERIODS, indexes = @Index(name = "idx_presence_worker_dates", columnList = "worker_id, start_date, end_date"))
public class PresencePeriod {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "worker_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Worker worker;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private GeographicZone zone;

    /**
     * When the visitors were told the advertiser arrived for this stay (city alerts, "notify me" alerts): once per
     * stay, kept when the calendar is saved again with the stay under way in the same city.
     */
    @Column(name = "announced_at")
    private java.time.Instant announcedAt;

    public PresencePeriod(Worker worker, LocalDate startDate, LocalDate endDate, GeographicZone zone) {
        this.worker = worker;
        this.startDate = startDate;
        this.endDate = endDate;
        this.zone = zone;
    }

    /** The stay includes this day. */
    public boolean includes(LocalDate day) {
        return !day.isBefore(startDate) && !day.isAfter(endDate);
    }
}
