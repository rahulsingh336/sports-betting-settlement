package com.sportygroup.betting.eventconsumer.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sportygroup.betting.eventconsumer.consumer.EventOutcomeConsumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.mockito.ArgumentCaptor;
import com.sportygroup.betting.common.event.EventOutcome;
import com.sportygroup.betting.common.settlement.BetSettlementMessage;
import com.sportygroup.betting.eventconsumer.producer.BetSettlementProducer;
import com.sportygroup.betting.persistence.entity.Bet;
import com.sportygroup.betting.persistence.entity.BetStatus;
import com.sportygroup.betting.persistence.repository.BetRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class BetMatchingServiceTest {
    private final BetRepository repository = mock(BetRepository.class);
    private final BetSettlementProducer producer = mock(BetSettlementProducer.class);
    private final BetMatchingService service = new BetMatchingService(repository, producer);
    private final EventOutcome outcome = new EventOutcome(1001L, "India vs Australia", 10L);
    private final BigDecimal amount = new BigDecimal("500.00");

    @Test
    void publishesWinnerAndLoserWithTheirPredictionsAndLeavesBothPending() {
        Bet winner = bet(1L, 10L);
        Bet loser = bet(2L, 20L);
        when(repository.findByEventIdAndStatus(1001L, BetStatus.PENDING))
                .thenReturn(List.of(winner, loser));

        service.process(outcome);

        verify(producer).publish(new BetSettlementMessage(1L, 101L, 1001L, 1L, 10L, amount, "WON"));
        verify(producer).publish(new BetSettlementMessage(2L, 101L, 1001L, 1L, 20L, amount, "LOST"));
        verifyNoMoreInteractions(producer);
        assertEquals(BetStatus.PENDING, winner.getStatus());
        assertEquals(BetStatus.PENDING, loser.getStatus());
    }

    @Test
    void publishesNothingWhenNoPendingBetsMatch() {
        when(repository.findByEventIdAndStatus(1001L, BetStatus.PENDING)).thenReturn(List.of());

        service.process(outcome);

        verify(repository).findByEventIdAndStatus(1001L, BetStatus.PENDING);
        verifyNoInteractions(producer);
    }

    @Test
    void propagatesPublicationFailureAfterFirstSuccessfulSend() {
        when(repository.findByEventIdAndStatus(1001L, BetStatus.PENDING))
                .thenReturn(List.of(bet(1L, 10L), bet(2L, 20L), bet(3L, 10L)));
        var failure = new IllegalStateException("RocketMQ unavailable");
        doNothing().doThrow(failure).when(producer).publish(any());

        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.process(outcome)));
        verify(producer, times(2)).publish(any());
    }

    @Test
    void propagatesFirstPublicationFailure() {
        when(repository.findByEventIdAndStatus(1001L, BetStatus.PENDING)).thenReturn(List.of(bet(1L, 10L)));
        var failure = new IllegalStateException("RocketMQ unavailable");
        doThrow(failure).when(producer).publish(any());

        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.process(outcome)));
    }

    @Test
    void rejectsNullOutcomeBeforeLookup() {
        assertThrows(IllegalArgumentException.class, () -> service.process(null));
        verifyNoInteractions(repository, producer);
    }

    @ParameterizedTest
    @CsvSource({",Final,10", "0,Final,10", "-1,Final,10", "1001,,10", "1001,'   ',10",
            "1001,Final,", "1001,Final,0", "1001,Final,-1"})
    void rejectsInvalidOutcomeBeforeLookup(Long eventId, String name, Long actualWinnerId) {
        var invalid = new EventOutcome(eventId, name, actualWinnerId);
        assertThrows(IllegalArgumentException.class, () -> service.process(invalid));
        verifyNoInteractions(repository, producer);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void replayAfterPartialFailurePublishesOnlyStillPendingBets(boolean firstCommitted) throws Exception {
        Bet first = bet(1L, 10L);
        Bet second = bet(2L, 20L);
        Bet third = bet(3L, 10L);
        List<Bet> all = List.of(first, second, third);
        when(repository.findByEventIdAndStatus(1001L, BetStatus.PENDING))
                .thenReturn(all, firstCommitted ? List.of(second, third) : all);
        var failure = new IllegalStateException("RocketMQ unavailable");
        doNothing().doThrow(failure).doNothing().when(producer).publish(any());
        var mapper = new ObjectMapper();
        var listener = new EventOutcomeConsumer(service, mapper);
        var record = new ConsumerRecord<byte[], byte[]>("event-outcomes", 0, 5L, null,
                mapper.writeValueAsBytes(outcome));

        assertSame(failure, assertThrows(IllegalStateException.class, () -> listener.consume(record)));
        if (firstCommitted) {
            first.settle(BetStatus.WON);
        }
        listener.consume(record);

        var messages = ArgumentCaptor.forClass(BetSettlementMessage.class);
        List<Long> expected = firstCommitted ? List.of(1L, 2L, 2L, 3L) : List.of(1L, 2L, 1L, 2L, 3L);
        verify(producer, times(expected.size())).publish(messages.capture());
        assertEquals(expected, messages.getAllValues().stream().map(BetSettlementMessage::betId).toList());
        verify(repository, times(2)).findByEventIdAndStatus(1001L, BetStatus.PENDING);
    }

    private Bet bet(long id, long prediction) {
        Bet bet = new Bet(101L, 1001L, 1L, prediction, amount);
        ReflectionTestUtils.setField(bet, "betId", id);
        return bet;
    }
}
