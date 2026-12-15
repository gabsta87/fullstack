package com.serv.database.entities;

import com.serv.common.PhotoType;
import com.serv.common.TableNames;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

/**
 * A photo of an advertiser's gallery.
 */
@Entity
@Data
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@Table(name = TableNames.PHOTOS, indexes = {
        @Index(name = "idx_photo_worker", columnList = "worker_id")
})
public class Photo extends Media{

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // see AppSetting.name
    @Column(name = "photo_type", nullable = false, columnDefinition = "VARCHAR(255) DEFAULT 'GALLERY'")
    private PhotoType type = PhotoType.GALLERY;

}
