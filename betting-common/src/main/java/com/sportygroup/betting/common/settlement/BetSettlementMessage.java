package com.sportygroup.betting.common.settlement;

import java.math.BigDecimal;

public record BetSettlementMessage(
        Long betId,
        Long userId,
        Long eventId,
        Long eventMarketId,
        Long eventWinnerId,
        BigDecimal betAmount,
        String status
) {
}