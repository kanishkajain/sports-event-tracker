package com.sporty.eventtracker.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sporty.eventtracker.dto.EventStatus;
import com.sporty.eventtracker.dto.StatusUpdateRequest;
import com.sporty.eventtracker.error.GlobalExceptionHandler;
import com.sporty.eventtracker.service.EventLifecycleService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Slice test for the status endpoint: validation + happy path + error envelope.
 * Doesn't load the full app context — just the controller
 * <p>
 */
@WebMvcTest(StatusController.class)
@Import(GlobalExceptionHandler.class)
class StatusControllerTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockBean EventLifecycleService lifecycle;

    @Test
    void postLive_returns200WithBody_andDelegatesToService() throws Exception {
        String body = "{\"eventId\":\"evt-1\",\"status\":\"live\"}";
        mvc.perform(post("/api/events/status").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value("evt-1"))
                .andExpect(jsonPath("$.status").value("LIVE"))
                .andExpect(jsonPath("$.message").value("Event is live"));
        verify(lifecycle).handleStatusUpdate(eq("evt-1"), eq(EventStatus.LIVE));
    }

    @Test
    void acceptsNotLiveString() throws Exception {
        String body = "{\"eventId\":\"evt-3\",\"status\":\"not live\"}";
        mvc.perform(post("/api/events/status").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value("evt-3"))
                .andExpect(jsonPath("$.status").value("NOT_LIVE"))
                .andExpect(jsonPath("$.message").value("Event is not live"));
        verify(lifecycle).handleStatusUpdate(eq("evt-3"), eq(EventStatus.NOT_LIVE));
    }

    @Test
    void rejectsUppercaseLive() throws Exception {
        // Case-sensitive: "LIVE" is not the canonical "live".
        String body = "{\"eventId\":\"evt-7\",\"status\":\"LIVE\"}";
        mvc.perform(post("/api/events/status").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Must be 'live' or 'not live'")));
    }

    @Test
    void rejectsAliasNotLiveUnderscore() throws Exception {
        // Alias forms like "NOT_LIVE" / "notlive" / "not_live" not accepted.
        String body = "{\"eventId\":\"evt-8\",\"status\":\"NOT_LIVE\"}";
        mvc.perform(post("/api/events/status").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsBlankEventId_returnsErrorEnvelope() throws Exception {
        String body = "{\"eventId\":\"\",\"status\":\"live\"}";
        mvc.perform(post("/api/events/status").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.path").value("/api/events/status"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("eventId"));
        verify(lifecycle, never()).handleStatusUpdate(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsMissingStatus() throws Exception {
        String body = "{\"eventId\":\"evt-4\"}";
        mvc.perform(post("/api/events/status").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("status"));
    }

    @Test
    void rejectsOverlongEventId() throws Exception {
        // 129 chars — one above the @Size(max=128) cap.
        String tooLong = "a".repeat(129);
        String body = "{\"eventId\":\"" + tooLong + "\",\"status\":\"live\"}";
        mvc.perform(post("/api/events/status").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("eventId"));
        verify(lifecycle, never()).handleStatusUpdate(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }
}
