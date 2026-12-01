package com.example.demo.application.usecases;

import com.example.demo.domain.claim.Claim;
import com.example.demo.domain.claim.ClaimNotFoundException;
import com.example.demo.domain.claim.ClaimRepository;
import com.example.demo.domain.claim.ClaimStatus;
import com.example.demo.domain.claim.InvalidStatusTransitionException;
import com.example.demo.domain.claim.events.ClaimStatusChanged;
import com.example.demo.user.domain.UnauthorizedException;
import com.example.demo.user.domain.UserId;
import com.example.demo.user.domain.UserRepository;
import com.example.demo.user.domain.UserRole;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static com.example.demo.support.ClaimFixtures.aClaim;
import static com.example.demo.support.ClaimFixtures.aUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UpdateClaimStatusUseCase")
class UpdateClaimStatusUseCaseTest {

    private static final String CDC_FLAG = "cdcEnabled";

    @Mock private ClaimRepository claimRepository;
    @Mock private UserRepository userRepository;
    @Mock private ApplicationEventPublisher eventPublisher;

    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final UUID adminId = UUID.randomUUID();
    private UpdateClaimStatusUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new UpdateClaimStatusUseCase(claimRepository, userRepository, meterRegistry, eventPublisher);
    }

    private UpdateClaimStatusCommand moveTo(Claim claim, ClaimStatus target) {
        return new UpdateClaimStatusCommand(claim.getClaimId(), target, adminId);
    }

    private void givenCallerHasRole(UserRole role) {
        when(userRepository.findById(UserId.of(adminId))).thenReturn(Optional.of(aUser(adminId, role)));
    }

    private Claim givenStoredClaimIn(ClaimStatus status) {
        Claim claim = aClaim().buildInStatus(status);
        when(claimRepository.findById(claim.getClaimId())).thenReturn(Optional.of(claim));
        return claim;
    }

    private void givenSaveEchoesTheClaim() {
        when(claimRepository.save(any(Claim.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Nested
    @DisplayName("authorisation")
    class Authorisation {

        @Test
        void refusesACallerThatDoesNotExist() {
            when(userRepository.findById(UserId.of(adminId))).thenReturn(Optional.empty());

            assertThatThrownBy(() -> useCase.execute(new UpdateClaimStatusCommand(UUID.randomUUID(), ClaimStatus.APPROVED, adminId)))
                    .isInstanceOf(UnauthorizedException.class);

            verifyNoInteractions(claimRepository);
        }

        @Test
        void refusesAClaimantBeforeTouchingAnyClaim() {
            givenCallerHasRole(UserRole.CLAIMANT);

            assertThatThrownBy(() -> useCase.execute(new UpdateClaimStatusCommand(UUID.randomUUID(), ClaimStatus.APPROVED, adminId)))
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessageContaining("admin");

            verifyNoInteractions(claimRepository, eventPublisher);
        }
    }

    @Nested
    @DisplayName("as an admin")
    class AsAdmin {

        @BeforeEach
        void adminIsAuthenticated() {
            givenCallerHasRole(UserRole.ADMIN);
        }

        @Test
        void reportsAMissingClaim() {
            UUID missing = UUID.randomUUID();
            when(claimRepository.findById(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> useCase.execute(new UpdateClaimStatusCommand(missing, ClaimStatus.APPROVED, adminId)))
                    .isInstanceOf(ClaimNotFoundException.class);
        }

        @Test
        void persistsALegalTransition() {
            Claim claim = givenStoredClaimIn(ClaimStatus.SUBMITTED);
            givenSaveEchoesTheClaim();

            Claim result = useCase.execute(moveTo(claim, ClaimStatus.UNDER_REVIEW));

            assertThat(result.getStatus()).isEqualTo(ClaimStatus.UNDER_REVIEW);
            verify(claimRepository).save(claim);
        }

        @Test
        void neverPersistsAnIllegalTransition() {
            Claim claim = givenStoredClaimIn(ClaimStatus.CLOSED);

            assertThatThrownBy(() -> useCase.execute(moveTo(claim, ClaimStatus.SUBMITTED)))
                    .isInstanceOf(InvalidStatusTransitionException.class);

            verify(claimRepository, never()).save(any());
            verifyNoInteractions(eventPublisher);
            assertThat(meterRegistry.getMeters()).isEmpty();
        }

        @Test
        void publishesTheStatusChangeDirectlyWhenCdcIsDisabled() {
            ReflectionTestUtils.setField(useCase, CDC_FLAG, false);
            Claim claim = givenStoredClaimIn(ClaimStatus.UNDER_REVIEW);
            givenSaveEchoesTheClaim();

            useCase.execute(moveTo(claim, ClaimStatus.APPROVED));

            ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
            verify(eventPublisher).publishEvent(published.capture());
            assertThat(published.getValue()).isInstanceOfSatisfying(ClaimStatusChanged.class, event -> {
                assertThat(event.oldStatus()).isEqualTo(ClaimStatus.UNDER_REVIEW);
                assertThat(event.newStatus()).isEqualTo(ClaimStatus.APPROVED);
            });
        }

        @Test
        void leavesEventPublishingToDebeziumWhenCdcIsEnabled() {
            ReflectionTestUtils.setField(useCase, CDC_FLAG, true);
            Claim claim = givenStoredClaimIn(ClaimStatus.UNDER_REVIEW);
            givenSaveEchoesTheClaim();

            useCase.execute(moveTo(claim, ClaimStatus.REJECTED));

            verifyNoInteractions(eventPublisher);
        }

        @Test
        void countsTheTransitionByOldAndNewStatus() {
            Claim claim = givenStoredClaimIn(ClaimStatus.SUBMITTED);
            givenSaveEchoesTheClaim();

            useCase.execute(moveTo(claim, ClaimStatus.REJECTED));

            double count = meterRegistry.get("claims.status.changed")
                    .tag("oldStatus", "SUBMITTED")
                    .tag("newStatus", "REJECTED")
                    .counter().count();
            assertThat(count).isEqualTo(1.0);
        }
    }
}
