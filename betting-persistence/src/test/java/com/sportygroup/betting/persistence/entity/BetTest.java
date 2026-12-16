package com.sportygroup.betting.persistence.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BetTest {
    private final Bet bet = new Bet(101L, 1001L, 1L, 10L, new BigDecimal("500.00"));

    @Test
    void newBetStartsPending() {
        assertNull(bet.getBetId());
        assertEquals(BetStatus.PENDING, bet.getStatus());
    }

    @ParameterizedTest
    @EnumSource(value = BetStatus.class, names = {"WON", "LOST"})
    void pendingBetAcceptsTerminalResultAndItsDuplicate(BetStatus result) {
        bet.settle(result);
        assertEquals(result, bet.getStatus());
        bet.settle(result);
        assertEquals(result, bet.getStatus());
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(value = BetStatus.class, names = "PENDING")
    void rejectsInvalidResultWithoutChangingState(BetStatus result) {
        assertThrows(IllegalArgumentException.class, () -> bet.settle(result));
        assertEquals(BetStatus.PENDING, bet.getStatus());
    }

    @ParameterizedTest
    @CsvSource({"WON, LOST", "LOST, WON"})
    void conflictingSecondResultCannotOverwriteOriginalResult(BetStatus first, BetStatus second) {
        bet.settle(first);
        assertThrows(IllegalStateException.class, () -> bet.settle(second));
        assertThrows(IllegalArgumentException.class, () -> bet.settle(null));
        assertThrows(IllegalArgumentException.class, () -> bet.settle(BetStatus.PENDING));
        assertEquals(first, bet.getStatus());
    }

    @ParameterizedTest
    @CsvSource({"10, WON", "20, LOST"})
    void determinesResultWithoutSettling(long actualWinnerId, BetStatus expected) {
        assertEquals(expected, bet.determineResult(actualWinnerId));
        assertEquals(BetStatus.PENDING, bet.getStatus());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void rejectsInvalidActualWinner(Long id) {
        assertThrows(IllegalArgumentException.class, () -> bet.determineResult(id));
        assertEquals(BetStatus.PENDING, bet.getStatus());
    }

    @ParameterizedTest
    @CsvSource({",1001,1,10", "101,0,1,10", "101,1001,-1,10", "101,1001,1,"})
    void rejectsInvalidIdentifiers(Long user, Long event, Long market, Long prediction) {
        assertThrows(IllegalArgumentException.class, () -> new Bet(user, event, market, prediction, BigDecimal.ONE));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-0.01"})
    void rejectsMissingOrNonPositiveAmount(BigDecimal amount) {
        assertThrows(IllegalArgumentException.class, () -> new Bet(101L, 1001L, 1L, 10L, amount));
    }
}
