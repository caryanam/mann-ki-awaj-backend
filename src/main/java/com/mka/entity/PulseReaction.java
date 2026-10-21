package com.mka.entity;

import com.mka.enums.ReactionType;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

@Entity
@Table(
        name = "pulse_reactions",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_pulse_reactions_item_user", columnNames = {"pulse_item_id", "user_id"})
        },
        indexes = {
                @Index(name = "idx_pulse_reactions_item", columnList = "pulse_item_id")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class PulseReaction extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pulse_item_id", nullable = false)
    private PulseItem pulseItem;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "reaction_type", nullable = false, length = 50)
    private ReactionType reactionType;
}
