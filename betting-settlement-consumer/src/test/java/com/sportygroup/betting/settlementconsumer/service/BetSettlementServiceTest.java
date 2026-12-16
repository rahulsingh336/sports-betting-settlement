package com.sportygroup.betting.settlementconsumer.service;

import com.sportygroup.betting.common.settlement.BetSettlementMessage;
import com.sportygroup.betting.persistence.entity.Bet;
import com.sportygroup.betting.persistence.entity.BetStatus;
import com.sportygroup.betting.persistence.repository.BetRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BetSettlementServiceTest {
    private final BetRepository repository = mock(BetRepository.class);
    private final BetSettlementService service = new BetSettlementService(repository);
    private final Bet bet = new Bet(101L, 1001L, 1L, 10L, new BigDecimal("500.00"));

    @BeforeEach
    void assignGeneratedBetId() {
        ReflectionTestUtils.setField(bet, "betId", 1L);
    }

    @ParameterizedTest
    @EnumSource(value = BetStatus.class, names = {"WON", "LOST"})
    void appliesResultAndAcceptsDuplicateDelivery(BetStatus result) {
        when(repository.findById(1L)).thenReturn(Optional.of(bet));
        BetSettlementMessage message = message(result);

        service.settle(message);
        assertEquals(result, bet.getStatus());
        service.settle(message);
        assertEquals(result, bet.getStatus());
    }

    @Test
    void rejectsConflictingSettlementAndKeepsOriginalResult() {
        when(repository.findById(1L)).thenReturn(Optional.of(bet));
        bet.settle(BetStatus.LOST);

        assertThrows(IllegalStateException.class, () -> service.settle(message(BetStatus.WON)));
        assertEquals(BetStatus.LOST, bet.getStatus());
    }

    @Test
    void reportsUnknownBetId() {
        when(repository.findById(1L)).thenReturn(Optional.empty());

        var error = assertThrows(IllegalArgumentException.class,
                () -> service.settle(message(BetStatus.WON)));
        assertEquals("Bet not found: 1", error.getMessage());
    }

    @Test
    void rejectsNullMessageBeforeLookup() {
        assertThrows(IllegalArgumentException.class, () -> service.settle(null));
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @CsvSource({
            ",101,1001,1,10,500,WON", "0,101,1001,1,10,500,WON",
            "1,,1001,1,10,500,WON", "1,-1,1001,1,10,500,WON",
            "1,101,,1,10,500,WON", "1,101,0,1,10,500,WON",
            "1,101,1001,,10,500,WON", "1,101,1001,-1,10,500,WON",
            "1,101,1001,1,,500,WON", "1,101,1001,1,0,500,WON",
            "1,101,1001,1,10,,WON", "1,101,1001,1,10,0,WON", "1,101,1001,1,10,-1,WON",
            "1,101,1001,1,10,500,", "1,101,1001,1,10,500,PENDING", "1,101,1001,1,10,500,UNKNOWN"
    })
    void rejectsInvalidMessageBeforeLookup(Long id, Long user, Long event, Long market,
                                           Long prediction, BigDecimal amount, String status) {
        var invalid = new BetSettlementMessage(id, user, event, market, prediction, amount, status);
        assertThrows(IllegalArgumentException.class, () -> service.settle(invalid));
        verifyNoInteractions(repository);
        assertEquals(BetStatus.PENDING, bet.getStatus());
    }

    @ParameterizedTest
    @CsvSource({"2,101,1001,1,10,500", "1,102,1001,1,10,500", "1,101,1002,1,10,500",
            "1,101,1001,2,10,500", "1,101,1001,1,20,500", "1,101,1001,1,10,500.01"})
    void rejectsMismatchedBetWithoutChangingState(Long id, Long user, Long event, Long market,
                                                  Long prediction, BigDecimal amount) {
        when(repository.findById(id)).thenReturn(Optional.of(bet));
        var mismatch = new BetSettlementMessage(id, user, event, market, prediction, amount, "WON");

        assertThrows(IllegalArgumentException.class, () -> service.settle(mismatch));
        assertEquals(BetStatus.PENDING, bet.getStatus());
    }

    @Test
    void acceptsNumericallyEqualAmountWithDifferentScale() {
        when(repository.findById(1L)).thenReturn(Optional.of(bet));
        service.settle(new BetSettlementMessage(1L, 101L, 1001L, 1L, 10L, new BigDecimal("500"), "WON"));
        assertEquals(BetStatus.WON, bet.getStatus());
    }

    private BetSettlementMessage message(BetStatus result) {
        return new BetSettlementMessage(1L, 101L, 1001L, 1L, 10L, bet.getBetAmount(), result.name());
    }
}
