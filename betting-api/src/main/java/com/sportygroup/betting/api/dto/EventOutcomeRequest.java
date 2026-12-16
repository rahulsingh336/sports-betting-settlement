package com.sportygroup.betting.api.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record EventOutcomeRequest(
        @NotNull(message = "Event ID is required")
        @Positive(message = "Event ID must be positive")
        Long eventId,

        @NotBlank(message = "Event name is required")
        String eventName,

        @NotNull(message = "Event winner ID is required")
        @Positive(message = "Event winner ID must be positive")
        Long eventWinnerId
) {
    // Reject scalar coercions for this request only. Bean Validation handles missing values.
    @JsonCreator
    static EventOutcomeRequest fromJson(@JsonProperty("eventId") JsonNode eventId,
                                        @JsonProperty("eventName") JsonNode eventName,
                                        @JsonProperty("eventWinnerId") JsonNode eventWinnerId) {
        if (eventName != null && !eventName.isNull() && !eventName.isTextual()) {
            throw new IllegalArgumentException("Event name must be a string");
        }
        return new EventOutcomeRequest(readId(eventId), eventName == null ? null : eventName.textValue(),
                readId(eventWinnerId));
    }

    private static Long readId(JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber() || !value.canConvertToLong()) {
            throw new IllegalArgumentException("ID must be a 64-bit integer");
        }
        return value.longValue();
    }
}
