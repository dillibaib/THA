package com.example.demo.application.usecases;

import com.example.demo.application.exceptions.UnauthorizedClaimAccessException;
import com.example.demo.domain.claim.Claim;
import com.example.demo.domain.claim.ClaimNotFoundException;
import com.example.demo.domain.claim.ClaimRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static com.example.demo.support.ClaimFixtures.aClaim;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GetClaimUseCase (ownership rule)")
class GetClaimUseCaseTest {

    @Mock private ClaimRepository claimRepository;
    @InjectMocks private GetClaimUseCase useCase;

    @Test
    void returnsTheClaimToItsOwner() {
        Claim claim = aClaim().build();
        when(claimRepository.findById(claim.getClaimId())).thenReturn(Optional.of(claim));

        Claim result = useCase.execute(new GetClaimQuery(claim.getClaimId(), claim.getUserId()));

        assertThat(result).isSameAs(claim);
    }

    @Test
    void forbidsAnotherUserFromReadingSomeoneElsesClaim() {
        Claim claim = aClaim().build();
        UUID intruder = UUID.randomUUID();
        when(claimRepository.findById(claim.getClaimId())).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> useCase.execute(new GetClaimQuery(claim.getClaimId(), intruder)))
                .isInstanceOf(UnauthorizedClaimAccessException.class);
    }

    @Test
    void reportsAClaimThatDoesNotExist() {
        UUID missing = UUID.randomUUID();
        when(claimRepository.findById(missing)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(new GetClaimQuery(missing, UUID.randomUUID())))
                .isInstanceOf(ClaimNotFoundException.class);
    }
}
