package com.example.demo.adapter.in.messaging;

import com.example.demo.adapter.in.websocket.ClaimWebSocketHandler;
import com.example.demo.adapter.in.websocket.WebSocketMessage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("ClaimEventKafkaConsumer: Kafka events become WebSocket notifications")
class ClaimEventKafkaConsumerTest {

    private static final String CLAIM_ID = "11111111-1111-1111-1111-111111111111";
    private static final String OWNER_ID = "22222222-2222-2222-2222-222222222222";
    private static final String ADMIN_ID = "33333333-3333-3333-3333-333333333333";
    private static final long CDC_TIMESTAMP_MS = 1_700_000_000_000L;

    @Mock private ClaimWebSocketHandler webSocketHandler;
    private ClaimEventKafkaConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new ClaimEventKafkaConsumer(webSocketHandler, new ObjectMapper());
    }

    private WebSocketMessage captureBroadcastToAdmins() {
        ArgumentCaptor<WebSocketMessage> captor = ArgumentCaptor.forClass(WebSocketMessage.class);
        verify(webSocketHandler).broadcastToAdmins(captor.capture());
        return captor.getValue();
    }

    private WebSocketMessage captureBroadcastToUserAndAdmins(String expectedUserId) {
        ArgumentCaptor<WebSocketMessage> captor = ArgumentCaptor.forClass(WebSocketMessage.class);
        verify(webSocketHandler).broadcastToUserAndAdmins(org.mockito.ArgumentMatchers.eq(expectedUserId), captor.capture());
        return captor.getValue();
    }

    private static String envelope(String eventType, String payload) {
        return "{\"eventId\":\"evt-1\",\"eventType\":\"" + eventType + "\",\"payload\":" + payload + "}";
    }

    @Nested
    @DisplayName("domain events on claim-events")
    class DomainEvents {

        @Test
        void announcesANewClaimToAdminsOnly() {
            consumer.consumeDomainEvent(envelope("claim-submitted", "{\"claimId\":\"" + CLAIM_ID + "\"}"));

            WebSocketMessage message = captureBroadcastToAdmins();
            assertThat(message.type()).isEqualTo("CLAIM_SUBMITTED");
            assertThat(message.claimId()).isEqualTo(CLAIM_ID);
            assertThat(message.newStatus()).isEqualTo("SUBMITTED");
            assertThat(message.oldStatus()).isNull();
            verifyNoMoreInteractions(webSocketHandler);
        }

        @Test
        void usesThePayloadCorrelationIdWhenPresent() {
            consumer.consumeDomainEvent(envelope("claim-submitted",
                    "{\"claimId\":\"" + CLAIM_ID + "\",\"correlationId\":\"corr-42\"}"));

            assertThat(captureBroadcastToAdmins().correlationId()).isEqualTo("corr-42");
        }

        @Test
        void fallsBackToTheEventIdWhenThePayloadHasNoCorrelationId() {
            consumer.consumeDomainEvent(envelope("claim-submitted", "{\"claimId\":\"" + CLAIM_ID + "\"}"));

            assertThat(captureBroadcastToAdmins().correlationId()).isEqualTo("evt-1");
        }

        @Test
        void notifiesTheOwnerAndAdminsOfAStatusChange() {
            consumer.consumeDomainEvent(envelope("claim-status-changed",
                    "{\"claimId\":\"" + CLAIM_ID + "\",\"oldStatus\":\"SUBMITTED\",\"newStatus\":\"UNDER_REVIEW\","
                            + "\"userId\":\"" + OWNER_ID + "\"}"));

            WebSocketMessage message = captureBroadcastToUserAndAdmins(OWNER_ID);
            assertThat(message.type()).isEqualTo("CLAIM_STATUS_CHANGED");
            assertThat(message.oldStatus()).isEqualTo("SUBMITTED");
            assertThat(message.newStatus()).isEqualTo("UNDER_REVIEW");
        }

        @Test
        void notifiesAdminsOnlyWhenTheStatusChangeNamesNoUser() {
            consumer.consumeDomainEvent(envelope("claim-status-changed",
                    "{\"claimId\":\"" + CLAIM_ID + "\",\"oldStatus\":\"SUBMITTED\",\"newStatus\":\"REJECTED\"}"));

            assertThat(captureBroadcastToAdmins().newStatus()).isEqualTo("REJECTED");
        }

        /**
         * BUG F-7 (contract mismatch). The published AsyncAPI schema (ClaimStatusChangedMessage.json)
         * carries the acting admin in {@code changedBy} and has no {@code userId}. The consumer routes on
         * {@code userId}, so for a schema-conformant event the claim owner is never targeted and only admins are
         * notified: claimants get no live update in the default direct-Kafka mode. Needs a contract (Pact) test
         * against the real producer to settle which side is wrong.
         */
        @Test
        @Disabled("F-7: consumer reads payload.userId but the AsyncAPI contract defines changedBy (admin) and no userId")
        void shouldReachTheClaimOwnerForASchemaConformantEvent() {
            consumer.consumeDomainEvent(envelope("claim-status-changed",
                    "{\"claimId\":\"" + CLAIM_ID + "\",\"oldStatus\":\"SUBMITTED\",\"newStatus\":\"UNDER_REVIEW\","
                            + "\"changedBy\":\"" + ADMIN_ID + "\"}"));

            verify(webSocketHandler).broadcastToUserAndAdmins(anyString(), any(WebSocketMessage.class));
        }

        @Test
        void ignoresEventTypesItDoesNotKnow() {
            consumer.consumeDomainEvent(envelope("claim-archived", "{}"));

            verifyNoInteractions(webSocketHandler);
        }

        @Test
        void survivesAMalformedMessageWithoutThrowing() {
            assertThatCode(() -> consumer.consumeDomainEvent("{ this is not json")).doesNotThrowAnyException();

            verifyNoInteractions(webSocketHandler);
        }
    }

    @Nested
    @DisplayName("Debezium CDC events on cdc.demo-app.public.claims")
    class CdcEvents {

        private static String cdc(String op, String before, String after) {
            return "{\"op\":\"" + op + "\",\"ts_ms\":" + CDC_TIMESTAMP_MS + ",\"before\":" + before + ",\"after\":" + after + "}";
        }

        @Test
        void turnsAnInsertIntoAClaimSubmittedNotificationForAdmins() {
            consumer.consumeCdcEvent(cdc("c", "null",
                    "{\"claim_id\":\"" + CLAIM_ID + "\",\"status\":\"SUBMITTED\",\"user_id\":\"" + OWNER_ID + "\"}"));

            WebSocketMessage message = captureBroadcastToAdmins();
            assertThat(message.type()).isEqualTo("CLAIM_SUBMITTED");
            assertThat(message.claimId()).isEqualTo(CLAIM_ID);
            assertThat(message.timestamp()).isEqualTo(Instant.ofEpochMilli(CDC_TIMESTAMP_MS));
        }

        @Test
        void turnsAnUpdateIntoAStatusChangeForTheOwnerAndAdmins() {
            consumer.consumeCdcEvent(cdc("u",
                    "{\"status\":\"SUBMITTED\"}",
                    "{\"claim_id\":\"" + CLAIM_ID + "\",\"status\":\"APPROVED\",\"user_id\":\"" + OWNER_ID + "\"}"));

            WebSocketMessage message = captureBroadcastToUserAndAdmins(OWNER_ID);
            assertThat(message.type()).isEqualTo("CLAIM_STATUS_CHANGED");
            assertThat(message.oldStatus()).isEqualTo("SUBMITTED");
            assertThat(message.newStatus()).isEqualTo("APPROVED");
        }

        @Test
        void generatesAFreshCorrelationIdBecauseCdcCarriesNone() {
            consumer.consumeCdcEvent(cdc("c", "null", "{\"claim_id\":\"" + CLAIM_ID + "\"}"));

            assertThat(captureBroadcastToAdmins().correlationId()).isNotBlank();
        }

        @Test
        void ignoresDeletesAndSnapshotReads() {
            consumer.consumeCdcEvent(cdc("d", "{\"claim_id\":\"" + CLAIM_ID + "\"}", "null"));
            consumer.consumeCdcEvent(cdc("r", "null", "{\"claim_id\":\"" + CLAIM_ID + "\"}"));

            verifyNoInteractions(webSocketHandler);
        }

        @Test
        void survivesAMalformedMessageWithoutThrowing() {
            assertThatCode(() -> consumer.consumeCdcEvent("<<garbage>>")).doesNotThrowAnyException();

            verifyNoInteractions(webSocketHandler);
        }
    }
}
