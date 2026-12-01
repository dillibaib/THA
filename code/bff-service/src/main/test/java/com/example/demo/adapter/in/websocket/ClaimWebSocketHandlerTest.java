package com.example.demo.adapter.in.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("ClaimWebSocketHandler routing")
class ClaimWebSocketHandlerTest {

    private static final WebSocketMessage MESSAGE = new WebSocketMessage(
            "CLAIM_STATUS_CHANGED", "claim-1", "APPROVED", "UNDER_REVIEW", Instant.parse("2026-01-01T00:00:00Z"), "corr-1");

    private ClaimWebSocketHandler handler;

    @BeforeEach
    void setUp() {
        handler = new ClaimWebSocketHandler(new ObjectMapper().registerModule(new JavaTimeModule()));
    }

    private static WebSocketSession sessionFor(String userId, String... roles) {
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        if (userId != null) {
            attributes.put("userId", userId);
        }
        attributes.put("userRoles", List.of(roles));
        when(session.getAttributes()).thenReturn(attributes);
        when(session.getId()).thenReturn(UUID.randomUUID().toString());
        when(session.isOpen()).thenReturn(true);
        return session;
    }

    private static TextMessage anyText() {
        return any(TextMessage.class);
    }

    @Nested
    @DisplayName("connection lifecycle")
    class ConnectionLifecycle {

        @Test
        void registersAnAuthenticatedSession() {
            handler.afterConnectionEstablished(sessionFor("user-1", "claimant"));

            assertThat(handler.getActiveSessionCount()).isEqualTo(1);
            assertThat(handler.getActiveUserCount()).isEqualTo(1);
        }

        @Test
        void closesASessionThatCarriesNoUserId() throws IOException {
            WebSocketSession anonymous = sessionFor(null);

            handler.afterConnectionEstablished(anonymous);

            verify(anonymous).close();
            assertThat(handler.getActiveSessionCount()).isZero();
        }

        @Test
        void groupsSeveralTabsOfTheSameUserUnderOneUser() {
            handler.afterConnectionEstablished(sessionFor("user-1", "claimant"));
            handler.afterConnectionEstablished(sessionFor("user-1", "claimant"));

            assertThat(handler.getActiveSessionCount()).isEqualTo(2);
            assertThat(handler.getActiveUserCount()).isEqualTo(1);
        }

        @Test
        void forgetsASessionOnceItCloses() {
            WebSocketSession session = sessionFor("user-1", "claimant");
            handler.afterConnectionEstablished(session);

            handler.afterConnectionClosed(session, CloseStatus.NORMAL);

            assertThat(handler.getActiveSessionCount()).isZero();
            assertThat(handler.getActiveUserCount()).isZero();
        }
    }

    @Nested
    @DisplayName("broadcastToUserAndAdmins")
    class BroadcastToUserAndAdmins {

        @Test
        void reachesTheOwnerAndEveryAdminButNoOtherClaimant() throws IOException {
            WebSocketSession owner = sessionFor("owner", "claimant");
            WebSocketSession otherClaimant = sessionFor("someone-else", "claimant");
            WebSocketSession admin = sessionFor("admin", "admin");
            handler.afterConnectionEstablished(owner);
            handler.afterConnectionEstablished(otherClaimant);
            handler.afterConnectionEstablished(admin);

            handler.broadcastToUserAndAdmins("owner", MESSAGE);

            verify(owner).sendMessage(anyText());
            verify(admin).sendMessage(anyText());
            verify(otherClaimant, never()).sendMessage(anyText());
        }

        @Test
        void recognisesAdminRoleRegardlessOfCase() throws IOException {
            WebSocketSession admin = sessionFor("admin", "ADMIN");
            handler.afterConnectionEstablished(admin);

            handler.broadcastToUserAndAdmins("nobody", MESSAGE);

            verify(admin).sendMessage(anyText());
        }

        @Test
        void sendsTheMessageAsJsonCarryingTheClaimAndStatuses() throws IOException {
            WebSocketSession owner = sessionFor("owner", "claimant");
            handler.afterConnectionEstablished(owner);

            handler.broadcastToUserAndAdmins("owner", MESSAGE);

            var captor = org.mockito.ArgumentCaptor.forClass(TextMessage.class);
            verify(owner).sendMessage(captor.capture());
            assertThat(captor.getValue().getPayload())
                    .contains("\"claimId\":\"claim-1\"")
                    .contains("\"newStatus\":\"APPROVED\"")
                    .contains("\"oldStatus\":\"UNDER_REVIEW\"");
        }

        @Test
        void dropsASessionWhoseSocketHasAlreadyClosed() throws IOException {
            WebSocketSession stale = sessionFor("owner", "claimant");
            handler.afterConnectionEstablished(stale);
            when(stale.isOpen()).thenReturn(false);

            handler.broadcastToUserAndAdmins("owner", MESSAGE);

            verify(stale, never()).sendMessage(anyText());
            assertThat(handler.getActiveSessionCount()).isZero();
        }

        @Test
        void removesASessionWhenSendingToItFails() throws IOException {
            WebSocketSession broken = sessionFor("owner", "claimant");
            WebSocketSession healthy = sessionFor("admin", "admin");
            doThrow(new IOException("broken pipe")).when(broken).sendMessage(anyText());
            handler.afterConnectionEstablished(broken);
            handler.afterConnectionEstablished(healthy);

            handler.broadcastToUserAndAdmins("owner", MESSAGE);

            verify(healthy).sendMessage(anyText());
            assertThat(handler.getActiveSessionCount()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("broadcastToAdmins")
    class BroadcastToAdmins {

        @Test
        void skipsClaimants() throws IOException {
            WebSocketSession claimant = sessionFor("claimant-1", "claimant");
            WebSocketSession admin = sessionFor("admin-1", "admin");
            handler.afterConnectionEstablished(claimant);
            handler.afterConnectionEstablished(admin);

            handler.broadcastToAdmins(MESSAGE);

            verify(admin).sendMessage(anyText());
            verify(claimant, never()).sendMessage(anyText());
        }
    }

    @Nested
    @DisplayName("broadcastToUser")
    class BroadcastToUser {

        @Test
        void isSilentForAUserWithNoOpenSessions() {
            handler.broadcastToUser("ghost", MESSAGE);

            assertThat(handler.getActiveSessionCount()).isZero();
        }
    }
}
