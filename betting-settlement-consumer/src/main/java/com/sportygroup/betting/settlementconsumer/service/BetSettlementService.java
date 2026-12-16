package com.sportygroup.betting.settlementconsumer.service;

import com.sportygroup.betting.common.InvalidMessageException;
import com.sportygroup.betting.common.settlement.BetSettlementMessage;
import com.sportygroup.betting.persistence.entity.Bet;
import com.sportygroup.betting.persistence.entity.BetStatus;
import com.sportygroup.betting.persistence.repository.BetRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BetSettlementService {

    private static final Logger log =
            LoggerFactory.getLogger(BetSettlementService.class);

    private final BetRepository betRepository;

    public BetSettlementService(BetRepository betRepository) {
        this.betRepository = betRepository;
    }

    @Transactional
    public void settle(BetSettlementMessage message) {

        BetStatus result = validate(message);
        Bet bet = betRepository.findById(message.betId())
                .orElseThrow(() -> new InvalidMessageException("Bet not found: " + message.betId()));

        verifyIdentity(message, bet);
        log.debug("Processing settlement for bet {} with result {}", bet.getBetId(), result);
        bet.settle(result);
    }

    private static BetStatus validate(BetSettlementMessage message) {
        if (message == null) {
            throw new InvalidMessageException("Settlement message is required");
        }
        requirePositiveId(message.betId(), "Bet ID");
        requirePositiveId(message.userId(), "User ID");
        requirePositiveId(message.eventId(), "Event ID");
        requirePositiveId(message.eventMarketId(), "Event market ID");
        requirePositiveId(message.eventWinnerId(), "Predicted winner ID");
        if (message.betAmount() == null || message.betAmount().signum() <= 0) {
            throw new InvalidMessageException("Bet amount must be positive");
        }
        return switch (message.status()) {
            case "WON" -> BetStatus.WON;
            case "LOST" -> BetStatus.LOST;
            case null, default -> throw new InvalidMessageException("Settlement status must be WON or LOST");
        };
    }

    private static void requirePositiveId(Long id, String field) {
        if (id == null || id <= 0) {
            throw new InvalidMessageException(field + " must be positive");
        }
    }

    private static void verifyIdentity(BetSettlementMessage message, Bet bet) {
        if (!message.betId().equals(bet.getBetId())
                || !message.userId().equals(bet.getUserId())
                || !message.eventId().equals(bet.getEventId())
                || !message.eventMarketId().equals(bet.getEventMarketId())
                || !message.eventWinnerId().equals(bet.getEventWinnerId())
                || message.betAmount().compareTo(bet.getBetAmount()) != 0) {
            throw new InvalidMessageException("Settlement attributes do not match bet " + message.betId());
        }
    }
}
