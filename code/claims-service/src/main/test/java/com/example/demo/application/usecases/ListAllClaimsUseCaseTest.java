package com.example.demo.application.usecases;

import com.example.demo.domain.claim.Claim;
import com.example.demo.domain.claim.ClaimRepository;
import com.example.demo.domain.claim.ClaimStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static com.example.demo.support.ClaimFixtures.aClaim;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ListAllClaimsUseCase (admin filtering)")
class ListAllClaimsUseCaseTest {

    private final UUID someUser = UUID.randomUUID();
    private final List<Claim> expected = List.of(aClaim().build());

    @Mock private ClaimRepository claimRepository;
    @InjectMocks private ListAllClaimsUseCase useCase;

    @Test
    void returnsEverythingWhenNoFilterIsGiven() {
        when(claimRepository.findAll()).thenReturn(expected);

        assertThat(useCase.execute(ListAllClaimsQuery.all())).isEqualTo(expected);

        verifyNoMoreInteractions(claimRepository);
    }

    @Test
    void filtersByStatusOnly() {
        when(claimRepository.findAllByStatus(ClaimStatus.APPROVED)).thenReturn(expected);

        assertThat(useCase.execute(ListAllClaimsQuery.byStatus(ClaimStatus.APPROVED))).isEqualTo(expected);

        verifyNoMoreInteractions(claimRepository);
    }

    @Test
    void filtersByUserOnly() {
        when(claimRepository.findByUserId(someUser)).thenReturn(expected);

        assertThat(useCase.execute(ListAllClaimsQuery.byUserId(someUser))).isEqualTo(expected);

        verifyNoMoreInteractions(claimRepository);
    }

    @Test
    void combinesStatusAndUserFiltersInASingleQuery() {
        when(claimRepository.findAllByStatusAndUserId(ClaimStatus.REJECTED, someUser)).thenReturn(expected);

        assertThat(useCase.execute(ListAllClaimsQuery.byStatusAndUserId(ClaimStatus.REJECTED, someUser)))
                .isEqualTo(expected);

        verify(claimRepository).findAllByStatusAndUserId(ClaimStatus.REJECTED, someUser);
        verifyNoMoreInteractions(claimRepository);
    }

    @Test
    void treatsNullFiltersAsAbsent() {
        when(claimRepository.findAll()).thenReturn(expected);

        assertThat(useCase.execute(new ListAllClaimsQuery(null, null))).isEqualTo(expected);
    }
}
