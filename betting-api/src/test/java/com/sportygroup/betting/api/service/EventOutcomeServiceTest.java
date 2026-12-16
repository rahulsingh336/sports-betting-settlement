package com.sportygroup.betting.api.service;

import com.sportygroup.betting.api.dto.EventOutcomeRequest;
import com.sportygroup.betting.common.event.EventOutcome;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventOutcomeServiceTest {
    @Mock
    private KafkaTemplate<String, EventOutcome> kafka;

    @Mock
    private CompletableFuture<SendResult<String, EventOutcome>> acknowledgement;

    private final EventOutcomeRequest request = new EventOutcomeRequest(1001L, "India vs Australia", 10L);
    private final EventOutcome outcome = new EventOutcome(1001L, "India vs Australia", 10L);

    @Test
    void publishesOutcomeToKafkaKeyedByEventId() {
        when(kafka.send("event-outcomes", "1001", outcome))
                .thenReturn(CompletableFuture.completedFuture(null));

        new EventOutcomeService(kafka).publishOutcome(request);

        verify(kafka).send("event-outcomes", "1001", outcome);
    }

    @Test
    void propagatesFailedKafkaAcknowledgementAsPublicationException() {
        var failure = new IllegalStateException("Kafka unavailable");
        when(kafka.send("event-outcomes", "1001", outcome))
                .thenReturn(CompletableFuture.failedFuture(failure));

        var error = assertThrows(EventPublicationException.class,
                () -> new EventOutcomeService(kafka).publishOutcome(request));

        assertInstanceOf(ExecutionException.class, error.getCause());
        assertSame(failure, error.getCause().getCause());
    }

    @Test
    void preservesTimeoutWhenAcknowledgementIsUncertain() throws Exception {
        var timeout = new TimeoutException();
        when(kafka.send("event-outcomes", "1001", outcome)).thenReturn(acknowledgement);
        when(acknowledgement.get(5, TimeUnit.SECONDS)).thenThrow(timeout);

        var error = assertThrows(EventPublicationException.class,
                () -> new EventOutcomeService(kafka).publishOutcome(request));
        assertSame(timeout, error.getCause());
    }

    @Test
    void restoresThreadInterruptionAndPreservesCause() throws Exception {
        var interruption = new InterruptedException();
        when(kafka.send("event-outcomes", "1001", outcome)).thenReturn(acknowledgement);
        when(acknowledgement.get(5, TimeUnit.SECONDS)).thenThrow(interruption);

        try {
            var error = assertThrows(EventPublicationException.class,
                    () -> new EventOutcomeService(kafka).publishOutcome(request));
            assertSame(interruption, error.getCause());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
