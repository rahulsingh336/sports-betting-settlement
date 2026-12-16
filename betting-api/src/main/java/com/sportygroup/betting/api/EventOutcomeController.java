package com.sportygroup.betting.api;

import com.sportygroup.betting.api.dto.EventOutcomeRequest;
import com.sportygroup.betting.api.service.EventOutcomeService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/events/outcomes")
public class EventOutcomeController {

    private final EventOutcomeService eventOutcomeService;

    public EventOutcomeController(
            EventOutcomeService eventOutcomeService
    ) {
        this.eventOutcomeService = eventOutcomeService;
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> publishOutcome(
            @Valid @RequestBody EventOutcomeRequest request
    ) {

        eventOutcomeService.publishOutcome(request);

        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(Map.of(
                        "message", "Event outcome published successfully",
                        "eventId", request.eventId()
                ));
    }
}

