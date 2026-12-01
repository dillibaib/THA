package com.example.demo.integration;

import com.example.demo.adapter.in.web.ClaimResponseMapper;
import com.example.demo.adapter.in.web.ClaimsController;
import com.example.demo.adapter.in.web.CsrfController;
import com.example.demo.adapter.in.web.ErrorTypeConstants;
import com.example.demo.adapter.in.web.SecurityExceptionHandler;
import com.example.demo.application.auth.AuthenticationFacade;
import com.example.demo.application.auth.ClaimsServicePort;
import com.example.demo.config.CookieAuthenticationFilter;
import com.example.demo.config.SecurityConfig;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exercises the BFF's real security chain (cookie-to-bearer filter, JWT resource server, role mapping,
 * CSRF, CORS) through MockMvc. Only the controllers' collaborators and the JWT decoder are replaced, so a
 * regression in {@link SecurityConfig} or {@link CookieAuthenticationFilter} fails here without Docker or Keycloak.
 */
@WebMvcTest(controllers = {ClaimsController.class, CsrfController.class})
@Import({SecurityConfig.class, CookieAuthenticationFilter.class, SecurityExceptionHandler.class, ErrorTypeConstants.class})
@DisplayName("BFF security chain")
class BffSecurityChainIntegrationTest {

    private static final String ACCESS_COOKIE = "access_token";
    private static final String TOKEN = "valid-token";
    private static final String FRONTEND_ORIGIN = "http://localhost:3001";
    private static final String CLAIM_PAYLOAD = """
            {"incidentDate":"2026-01-10","incidentLocation":"123 Main Street","description":"Rear-ended at a light","claimAmount":2500}
            """;

    @Autowired private MockMvc mockMvc;
    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoBean private AuthenticationFacade authenticationFacade;
    @MockitoBean private ClaimsServicePort claimsServicePort;
    @MockitoBean private ClaimResponseMapper claimResponseMapper;

    private static Jwt tokenWithRoles(String... roles) {
        return Jwt.withTokenValue(TOKEN)
                .header("alg", "none")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("realm_access", Map.of("roles", List.of(roles)))
                .build();
    }

    @BeforeEach
    void backendReturnsNoClaims() {
        when(authenticationFacade.getJwtTokenValue()).thenReturn(TOKEN);
        when(authenticationFacade.getCurrentUserId()).thenReturn(UUID.randomUUID());
        when(claimsServicePort.listClaims(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(List.of());
    }

    @Nested
    @DisplayName("authentication")
    class Authentication {

        @Test
        void rejectsARequestWithNoCredentials() throws Exception {
            mockMvc.perform(get("/api/claims")).andExpect(status().isUnauthorized());
        }

        @Test
        void acceptsAJwtCarriedInTheAccessTokenCookie() throws Exception {
            when(jwtDecoder.decode(TOKEN)).thenReturn(tokenWithRoles("claimant"));

            mockMvc.perform(get("/api/claims").cookie(new Cookie(ACCESS_COOKIE, TOKEN)))
                    .andExpect(status().isOk());
        }

        @Test
        void acceptsAJwtCarriedInTheAuthorizationHeader() throws Exception {
            when(jwtDecoder.decode(TOKEN)).thenReturn(tokenWithRoles("claimant"));

            mockMvc.perform(get("/api/claims").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                    .andExpect(status().isOk());
        }

        @Test
        void rejectsATokenTheDecoderRefuses() throws Exception {
            when(jwtDecoder.decode(TOKEN)).thenThrow(new BadJwtException("Jwt expired"));

            mockMvc.perform(get("/api/claims").cookie(new Cookie(ACCESS_COOKIE, TOKEN)))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void ignoresAnUnrelatedCookie() throws Exception {
            mockMvc.perform(get("/api/claims").cookie(new Cookie("refresh_token", TOKEN)))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void leavesTheCsrfBootstrapEndpointOpen() throws Exception {
            mockMvc.perform(get("/api/auth/csrf"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token").isNotEmpty())
                    .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"));
        }
    }

    @Nested
    @DisplayName("role-based access to /api/admin")
    class AdminAccess {

        private int statusForAdminPathWith(Jwt jwt) throws Exception {
            when(jwtDecoder.decode(TOKEN)).thenReturn(jwt);
            return mockMvc.perform(get("/api/admin/claims").cookie(new Cookie(ACCESS_COOKIE, TOKEN)))
                    .andReturn().getResponse().getStatus();
        }

        @Test
        void forbidsAClaimant() throws Exception {
            assertThat(statusForAdminPathWith(tokenWithRoles("claimant"))).isEqualTo(403);
        }

        @Test
        void forbidsAUserWithNoRoles() throws Exception {
            assertThat(statusForAdminPathWith(tokenWithRoles())).isEqualTo(403);
        }

        @Test
        void letsAnAdminThroughTheChain() throws Exception {
            assertThat(statusForAdminPathWith(tokenWithRoles("admin"))).isNotIn(401, 403);
        }

        @Test
        void matchesTheAdminRoleRegardlessOfCase() throws Exception {
            assertThat(statusForAdminPathWith(tokenWithRoles("ADMIN"))).isNotIn(401, 403);
        }

        @Test
        void treatsAnUnauthenticatedCallerAs401NotAs403() throws Exception {
            mockMvc.perform(get("/api/admin/claims")).andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("CSRF protection of state-changing calls")
    class CsrfProtection {

        @BeforeEach
        void aClaimantIsLoggedIn() {
            when(jwtDecoder.decode(TOKEN)).thenReturn(tokenWithRoles("claimant"));
        }

        @Test
        void blocksASubmissionWithoutACsrfToken() throws Exception {
            mockMvc.perform(post("/api/claims")
                            .cookie(new Cookie(ACCESS_COOKIE, TOKEN))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(CLAIM_PAYLOAD))
                    .andExpect(status().isForbidden());
        }

        @Test
        void allowsASubmissionCarryingAValidCsrfToken() throws Exception {
            int statusCode = mockMvc.perform(post("/api/claims")
                            .with(csrf())
                            .cookie(new Cookie(ACCESS_COOKIE, TOKEN))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(CLAIM_PAYLOAD))
                    .andReturn().getResponse().getStatus();

            assertThat(statusCode).isNotIn(401, 403);
        }
    }

    @Nested
    @DisplayName("CORS")
    class Cors {

        @Test
        void allowsPreflightFromTheFrontendOriginWithCredentials() throws Exception {
            mockMvc.perform(options("/api/claims")
                            .header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN))
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
        }

        @Test
        void refusesPreflightFromAnyOtherOrigin() throws Exception {
            mockMvc.perform(options("/api/claims")
                            .header(HttpHeaders.ORIGIN, "https://evil.example")
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                    .andExpect(status().isForbidden());
        }
    }
}
