package com.example.demo.adapter.in.web;

import com.example.demo.application.exceptions.UnauthorizedClaimAccessException;
import com.example.demo.application.exceptions.UserNotFoundException;
import com.example.demo.domain.claim.ClaimNotFoundException;
import com.example.demo.domain.claim.InvalidClaimException;
import com.example.demo.domain.claim.InvalidStatusTransitionException;
import com.example.demo.user.domain.UnauthorizedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;
import java.util.function.Supplier;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("ClaimExceptionHandler: domain errors become RFC 7807 problem responses")
class ClaimExceptionHandlerTest {

    private static final String ERROR_BASE_URL = "https://errors.test";
    private static final String FAILING_ENDPOINT = "/fail";

    private MockMvc mockMvc;
    private final ThrowingController controller = new ThrowingController();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ClaimExceptionHandler(new ErrorTypeConstants(ERROR_BASE_URL)))
                .build();
    }

    private void whenTheEndpointThrows(RuntimeException exception) {
        controller.failure = () -> exception;
    }

    @Test
    void mapsAnInvalidClaimToBadRequest() throws Exception {
        whenTheEndpointThrows(new InvalidClaimException("Incident date cannot be in the future"));

        mockMvc.perform(get(FAILING_ENDPOINT))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Error"))
                .andExpect(jsonPath("$.detail").value("Incident date cannot be in the future"))
                .andExpect(jsonPath("$.type").value(ERROR_BASE_URL + "/validation-error"));
    }

    @Test
    void mapsAnUnknownUserToBadRequest() throws Exception {
        whenTheEndpointThrows(new UserNotFoundException(UUID.randomUUID()));

        mockMvc.perform(get(FAILING_ENDPOINT)).andExpect(status().isBadRequest());
    }

    @Test
    void mapsAMissingClaimToNotFound() throws Exception {
        whenTheEndpointThrows(new ClaimNotFoundException(UUID.randomUUID()));

        mockMvc.perform(get(FAILING_ENDPOINT))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value(ERROR_BASE_URL + "/not-found"));
    }

    @Test
    void mapsAForeignClaimAccessToForbidden() throws Exception {
        whenTheEndpointThrows(new UnauthorizedClaimAccessException(UUID.randomUUID(), UUID.randomUUID()));

        mockMvc.perform(get(FAILING_ENDPOINT))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value(ERROR_BASE_URL + "/forbidden"));
    }

    /**
     * BUG F-1. {@code InvalidStatusTransitionException} has no handler, so an admin attempting an
     * illegal transition (e.g. CLOSED -> SUBMITTED) gets HTTP 500 instead of a client error. The BFF
     * already expects a 400 from this endpoint. Enable once a handler exists.
     */
    @Test
    @Disabled("F-1: no handler for InvalidStatusTransitionException - currently surfaces as HTTP 500")
    void shouldMapAnIllegalStatusTransitionToAClientError() throws Exception {
        whenTheEndpointThrows(new InvalidStatusTransitionException("Cannot transition from CLOSED to SUBMITTED"));

        mockMvc.perform(get(FAILING_ENDPOINT)).andExpect(status().is4xxClientError());
    }

    /** BUG F-1b. Same gap for the domain-level UnauthorizedException thrown for non-admin callers. */
    @Test
    @Disabled("F-1b: no handler for UnauthorizedException - currently surfaces as HTTP 500")
    void shouldMapANonAdminStatusUpdateToForbidden() throws Exception {
        whenTheEndpointThrows(new UnauthorizedException("Only admin users can update claim status"));

        mockMvc.perform(get(FAILING_ENDPOINT)).andExpect(status().isForbidden());
    }

    @RestController
    static class ThrowingController {
        Supplier<RuntimeException> failure = () -> new IllegalStateException("not configured");

        @GetMapping(FAILING_ENDPOINT)
        String fail() {
            throw failure.get();
        }
    }
}
