package com.sporty.eventtracker.controller;

import com.sporty.eventtracker.dto.StatusUpdateRequest;
import com.sporty.eventtracker.dto.StatusUpdateResponse;
import com.sporty.eventtracker.service.EventLifecycleService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/events")
public class StatusController {

    private static final Logger log = LoggerFactory.getLogger(StatusController.class);

    private final EventLifecycleService lifecycleService;

    public StatusController(EventLifecycleService lifecycleService) {
        this.lifecycleService = lifecycleService;
    }

    /**
     * Accept a status update for an event and update the in-memory state.
     * Returns 200 OK with a body echoing the eventId, status, and a
     * human-readable message. Validation errors surface as 400 from
     * Spring's default exception handling.
     */
    @PostMapping("/status")
    public ResponseEntity<StatusUpdateResponse> updateStatus(@Valid @RequestBody StatusUpdateRequest request) {
        log.atInfo()
                .setMessage("Received status update: eventId={} status={}")
                .addArgument(request.eventId())
                .addArgument(request.status())
                .addKeyValue("eventId", request.eventId())
                .addKeyValue("status", request.status())
                .log();
        lifecycleService.handleStatusUpdate(request.eventId(), request.status());
        return ResponseEntity.ok(StatusUpdateResponse.of(request.eventId(), request.status()));
    }
}
