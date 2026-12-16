package com.sportygroup.betting.common.event;

public record EventOutcome(
        Long eventId,
        String eventName,
        Long eventWinnerId
) {
}