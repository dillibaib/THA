package com.example.demo.adapter.in.websocket;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.socket.WebSocketHandler;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("WebSocketAuthInterceptor handshake")
class WebSocketAuthInterceptorTest {

    private static final String SUBJECT = "user-42";

    @Mock private JwtDecoder jwtDecoder;
    private WebSocketAuthInterceptor interceptor;

    private final MockHttpServletRequest servletRequest = new MockHttpServletRequest("GET", "/api/ws/claims");
    private final Map<String, Object> attributes = new HashMap<>();

    @BeforeEach
    void setUp() {
        interceptor = new WebSocketAuthInterceptor(jwtDecoder);
    }

    private boolean handshake() {
        return interceptor.beforeHandshake(
                new ServletServerHttpRequest(servletRequest),
                new ServletServerHttpResponse(new MockHttpServletResponse()),
                mock(WebSocketHandler.class),
                attributes);
    }

    private static Jwt jwtWithRoles(String... roles) {
        Jwt.Builder builder = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(SUBJECT)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300));
        if (roles.length > 0) {
            builder.claim("realm_access", Map.of("roles", List.of(roles)));
        } else {
            builder.claim("scope", "none");
        }
        return builder.build();
    }

    @Test
    void rejectsAHandshakeWithNoToken() {
        assertThat(handshake()).isFalse();

        verifyNoInteractions(jwtDecoder);
    }

    @Test
    void acceptsAValidCookieTokenAndRecordsTheUserAndRoles() {
        servletRequest.addHeader("Cookie", "theme=dark; access_token=cookie-token; other=1");
        when(jwtDecoder.decode("cookie-token")).thenReturn(jwtWithRoles("admin"));

        assertThat(handshake()).isTrue();

        assertThat(attributes).containsEntry("userId", SUBJECT).containsEntry("userRoles", List.of("admin"));
    }

    @Test
    void fallsBackToTheTokenQueryParameter() {
        servletRequest.setQueryString("token=query-token");
        when(jwtDecoder.decode("query-token")).thenReturn(jwtWithRoles("claimant"));

        assertThat(handshake()).isTrue();
    }

    @Test
    void prefersTheCookieOverTheQueryParameter() {
        servletRequest.addHeader("Cookie", "access_token=cookie-token");
        servletRequest.setQueryString("token=query-token");
        when(jwtDecoder.decode("cookie-token")).thenReturn(jwtWithRoles("claimant"));

        assertThat(handshake()).isTrue();
    }

    @Test
    void rejectsATokenTheDecoderRefuses() {
        servletRequest.addHeader("Cookie", "access_token=expired");
        when(jwtDecoder.decode("expired")).thenThrow(new JwtException("expired"));

        assertThat(handshake()).isFalse();
        assertThat(attributes).isEmpty();
    }

    @Test
    void recordsAnEmptyRoleListWhenTheTokenHasNoRealmAccess() {
        servletRequest.addHeader("Cookie", "access_token=plain");
        when(jwtDecoder.decode("plain")).thenReturn(jwtWithRoles());

        assertThat(handshake()).isTrue();

        assertThat(attributes).containsEntry("userRoles", List.of());
    }

    @Test
    void ignoresABlankCookieValueAndUsesTheQueryParameter() {
        servletRequest.addHeader("Cookie", "access_token=");
        servletRequest.setQueryString("token=query-token");
        when(jwtDecoder.decode("query-token")).thenReturn(jwtWithRoles("claimant"));

        assertThat(handshake()).isTrue();
    }
}
