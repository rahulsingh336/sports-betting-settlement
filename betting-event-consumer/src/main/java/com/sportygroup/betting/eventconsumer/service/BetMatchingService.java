package com.sportygroup.betting.eventconsumer.service;

import com.sportygroup.betting.common.InvalidMessageException;
import com.sportygroup.betting.common.event.EventOutcome;
import com.sportygroup.betting.common.settlement.BetSettlementMessage;
import com.sportygroup.betting.eventconsumer.producer.BetSettlementProducer;
import com.sportygroup.betting.persistence.entity.Bet;
import com.sportygroup.betting.persistence.entity.BetStatus;
import com.sportygroup.betting.persistence.repository.BetRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;


@Service
public class BetMatchingService {

    private static final Logger log =
            LoggerFactory.getLogger(BetMatchingService.class);

    private final BetRepository betRepository;
    private final BetSettlementProducer settlementProducer;

    public BetMatchingService(
            BetRepository betRepository,
            BetSettlementProducer settlementProducer) {

        this.betRepository = betRepository;
        this.settlementProducer = settlementProducer;
    }

    public void process(EventOutcome outcome) {

        validate(outcome);
        Long actualWinnerId = outcome.eventWinnerId();
        List<Bet> pendingBets =
                betRepository.findByEventIdAndStatus(
                        outcome.eventId(),
                        BetStatus.PENDING
                );

        log.info(
                "Found {} pending bets for event {}",
                pendingBets.size(),
                outcome.eventId()
        );

        for (Bet bet : pendingBets) {

            BetStatus result = bet.determineResult(actualWinnerId);

            BetSettlementMessage settlement =
                    new BetSettlementMessage(
                            bet.getBetId(),
                            bet.getUserId(),
                            bet.getEventId(),
                            bet.getEventMarketId(),
                            bet.getEventWinnerId(),
                            bet.getBetAmount(),
                            result.name()
                    );

            settlementProducer.publish(settlement);
        }
    }

    private static void validate(EventOutcome outcome) {
        if (outcome == null) {
            throw new InvalidMessageException("Event outcome is required");
        }
        if (outcome.eventId() == null || outcome.eventId() <= 0) {
            throw new InvalidMessageException("Event ID must be positive");
        }
        if (outcome.eventName() == null || outcome.eventName().isBlank()) {
            throw new InvalidMessageException("Event name is required");
        }
        if (outcome.eventWinnerId() == null || outcome.eventWinnerId() <= 0) {
            throw new InvalidMessageException("Actual winner ID must be positive");
        }
    }
}
