package com.example.demo.application.usecases;

import com.example.demo.application.exceptions.UserNotFoundException;
import com.example.demo.domain.claim.Claim;
import com.example.demo.domain.claim.ClaimRepository;
import com.example.demo.domain.claim.ClaimStatus;
import com.example.demo.domain.claim.InvalidClaimException;
import com.example.demo.domain.claim.events.ClaimSubmitted;
import com.example.demo.user.domain.UserId;
import com.example.demo.user.domain.UserRepository;
import com.example.demo.user.domain.UserRole;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static com.example.demo.support.ClaimFixtures.VALID_AMOUNT;
import static com.example.demo.support.ClaimFixtures.VALID_DESCRIPTION;
import static com.example.demo.support.ClaimFixtures.VALID_LOCATION;
import static com.example.demo.support.ClaimFixtures.aUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("CreateClaimUseCase")
class CreateClaimUseCaseTest {

    private static final String CDC_FLAG = "cdcEnabled";
    private static final String SUBMITTED_COUNTER = "claims.submitted";

    @Mock private ClaimRepository claimRepository;
    @Mock private UserRepository userRepository;
    @Mock private ApplicationEventPublisher eventPublisher;

    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final UUID userId = UUID.randomUUID();
    private CreateClaimUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new CreateClaimUseCase(claimRepository, userRepository, meterRegistry, eventPublisher);
    }

    private CreateClaimCommand validCommand() {
        return new CreateClaimCommand(userId, LocalDate.now().minusDays(1), VALID_LOCATION, VALID_DESCRIPTION, VALID_AMOUNT);
    }

    private void givenTheClaimantExists() {
        when(userRepository.findById(UserId.of(userId))).thenReturn(Optional.of(aUser(userId, UserRole.CLAIMANT)));
    }

    private void givenSaveEchoesTheClaim() {
        when(claimRepository.save(any(Claim.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void persistsASubmittedClaimOwnedByTheRequestingUser() {
        givenTheClaimantExists();
        givenSaveEchoesTheClaim();

        Claim result = useCase.execute(validCommand());

        ArgumentCaptor<Claim> saved = ArgumentCaptor.forClass(Claim.class);
        verify(claimRepository).save(saved.capture());
        assertThat(saved.getValue()).isSameAs(result);
        assertThat(result.getUserId()).isEqualTo(userId);
        assertThat(result.getStatus()).isEqualTo(ClaimStatus.SUBMITTED);
    }

    @Test
    void rejectsAClaimFromAnUnknownUserWithoutSavingAnything() {
        when(userRepository.findById(UserId.of(userId))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(validCommand())).isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(claimRepository, eventPublisher);
    }

    @Test
    void doesNotSaveAClaimThatBreaksADomainRule() {
        givenTheClaimantExists();
        var tooLarge = new CreateClaimCommand(userId, LocalDate.now(), VALID_LOCATION, VALID_DESCRIPTION,
                Claim.MAX_CLAIM_AMOUNT.add(BigDecimal.ONE));

        assertThatThrownBy(() -> useCase.execute(tooLarge)).isInstanceOf(InvalidClaimException.class);

        verify(claimRepository, never()).save(any());
    }

    @Test
    void publishesTheClaimSubmittedEventDirectlyWhenCdcIsDisabled() {
        ReflectionTestUtils.setField(useCase, CDC_FLAG, false);
        givenTheClaimantExists();
        givenSaveEchoesTheClaim();

        Claim result = useCase.execute(validCommand());

        ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(published.capture());
        assertThat(published.getValue()).isInstanceOfSatisfying(ClaimSubmitted.class,
                event -> assertThat(event.claimId()).isEqualTo(result.getClaimId()));
        assertThat(result.getDomainEvents()).as("events are cleared after publishing").isEmpty();
    }

    @Test
    void leavesEventPublishingToDebeziumWhenCdcIsEnabled() {
        ReflectionTestUtils.setField(useCase, CDC_FLAG, true);
        givenTheClaimantExists();
        givenSaveEchoesTheClaim();

        useCase.execute(validCommand());

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void countsEverySubmittedClaim() {
        givenTheClaimantExists();
        givenSaveEchoesTheClaim();

        useCase.execute(validCommand());
        useCase.execute(validCommand());

        double count = meterRegistry.get(SUBMITTED_COUNTER).counter().count();
        assertThat(count).isEqualTo(2.0);
    }
}
