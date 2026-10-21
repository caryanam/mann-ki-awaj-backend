package com.mka.entity;

import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "pulse_audit_logs", indexes = {
        @Index(name = "idx_pulse_audit_item", columnList = "pulse_item_id, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class PulseAuditLog extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pulse_item_id")
    private PulseItem pulseItem;

    @Column(name = "admin_email", nullable = false, length = 100)
    private String adminEmail;

    @Column(name = "action", nullable = false, length = 50)
    private String action;

    @Column(name = "details", columnDefinition = "TEXT")
    private String details;
}
