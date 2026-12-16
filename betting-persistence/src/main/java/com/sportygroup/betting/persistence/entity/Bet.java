package com.sportygroup.betting.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;

@Entity
@Table(
        name = "bets",
        indexes = {
                @Index(
                        name = "idx_bet_event_status",
                        columnList = "event_id,status"
                )
        }
)
public class Bet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long betId;

    @Column(nullable = false)
    private Long userId;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(nullable = false)
    private Long eventMarketId;

    @Column(nullable = false)
    private Long eventWinnerId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal betAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BetStatus status = BetStatus.PENDING;

    @Version
    private Long version;

    protected Bet() {
    }

    public Bet(
            Long userId,
            Long eventId,
            Long eventMarketId,
            Long predictedWinnerId,
            BigDecimal betAmount) {

        this.userId = requirePositiveId(userId, "User ID");
        this.eventId = requirePositiveId(eventId, "Event ID");
        this.eventMarketId = requirePositiveId(eventMarketId, "Event market ID");
        this.eventWinnerId = requirePositiveId(predictedWinnerId, "Predicted winner ID");
        if (betAmount == null || betAmount.signum() <= 0) {
            throw new IllegalArgumentException("Bet amount must be positive");
        }
        this.betAmount = betAmount;
    }

    private static Long requirePositiveId(Long id, String field) {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException(field + " must be positive");
        }
        return id;
    }

    public BetStatus determineResult(Long actualWinnerId) {
        requirePositiveId(actualWinnerId, "Actual winner ID");
        return eventWinnerId.equals(actualWinnerId) ? BetStatus.WON : BetStatus.LOST;
    }

    public void settle(BetStatus result) {
        if (result != BetStatus.WON && result != BetStatus.LOST) {
            throw new IllegalArgumentException("Settlement result must be WON or LOST");
        }
        if (status == result) {
            return;
        }
        if (status != BetStatus.PENDING) {
            throw new SettlementConflictException("Cannot change bet " + betId + " from " + status + " to " + result);
        }
        status = result;
    }

    public Long getBetId() {
        return betId;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getEventId() {
        return eventId;
    }

    public Long getEventMarketId() {
        return eventMarketId;
    }

    public Long getEventWinnerId() {
        return eventWinnerId;
    }

    public BigDecimal getBetAmount() {
        return betAmount;
    }

    public BetStatus getStatus() {
        return status;
    }

    public Long getVersion() {
        return version;
    }
}
