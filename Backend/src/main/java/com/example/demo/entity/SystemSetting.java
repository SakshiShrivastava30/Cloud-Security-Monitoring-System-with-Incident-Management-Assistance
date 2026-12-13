package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/** One organisation-wide setting, editable by Admins only. */
@Entity
@Table(name = "system_settings")
@Getter
@Setter
public class SystemSetting {

    @Id
    @Column(name = "setting_key", length = 80)
    private String key;

    @Column(name = "setting_value", nullable = false)
    private String value;

    private String updatedBy;

    private OffsetDateTime updatedAt = OffsetDateTime.now();
}
