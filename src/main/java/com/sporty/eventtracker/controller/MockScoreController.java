package com.sporty.eventtracker.controller;

import com.sporty.eventtracker.dto.ScoreApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stand-in for the real scoring API so the demo runs end-to-end without
 * an external service. Returns the spec-shaped payload with a fixed score:
 * <pre>{ "eventId": "<the one passed in>", "currentScore": "0:0" }</pre>
 * <p>
 * Lives in the same Spring app for simplicity. In a real deployment you'd
 * point app.external-api.url at the real endpoint and ignore this controller.
 */
@RestController
@RequestMapping("api/mock")
public class MockScoreController {

    private static final Logger log = LoggerFactory.getLogger(MockScoreController.class);
    private static final String DEFAULT_SCORE = "0:0";

    @GetMapping("/score")
    public ScoreApiResponse score(@RequestParam String eventId) {
        log.debug("Mock score requested for {}", eventId);
        return new ScoreApiResponse(eventId, DEFAULT_SCORE);
    }
}
