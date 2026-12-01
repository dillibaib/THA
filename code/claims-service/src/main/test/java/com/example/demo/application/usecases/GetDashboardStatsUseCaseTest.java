package com.example.demo.application.usecases;

import com.example.demo.domain.claim.ClaimRepository;
import com.example.demo.domain.claim.ClaimStatus;
import com.example.demo.domain.dashboard.DashboardStats;
import com.example.demo.user.domain.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GetDashboardStatsUseCase")
class GetDashboardStatsUseCaseTest {

    private static final GetDashboardStatsQuery ANY_QUERY = new GetDashboardStatsQuery(false);

    @Mock private UserRepository userRepository;
    @Mock private ClaimRepository claimRepository;

    private DashboardStats run() {
        return new GetDashboardStatsUseCase(userRepository, claimRepository).execute(ANY_QUERY);
    }

    @Test
    void aggregatesUserClaimAndPerStatusCounts() {
        when(userRepository.count()).thenReturn(7L);
        when(claimRepository.count()).thenReturn(12L);
        when(claimRepository.countGroupedByStatus())
                .thenReturn(Map.of(ClaimStatus.SUBMITTED, 5L, ClaimStatus.APPROVED, 7L));

        DashboardStats stats = run();

        assertThat(stats.totalUsers()).isEqualTo(7);
        assertThat(stats.totalClaims()).isEqualTo(12);
        assertThat(stats.claimsByStatus())
                .containsEntry(ClaimStatus.SUBMITTED, 5)
                .containsEntry(ClaimStatus.APPROVED, 7)
                .hasSize(2);
    }

    @Test
    void reportsAnEmptySystemAsZeros() {
        when(userRepository.count()).thenReturn(0L);
        when(claimRepository.count()).thenReturn(0L);
        when(claimRepository.countGroupedByStatus()).thenReturn(Map.of());

        DashboardStats stats = run();

        assertThat(stats.totalUsers()).isZero();
        assertThat(stats.totalClaims()).isZero();
        assertThat(stats.claimsByStatus()).isEmpty();
    }

    /**
     * Documents finding F-9: statuses with no claims are simply absent from the map, so API
     * consumers must default missing keys to zero themselves.
     */
    @Test
    void omitsStatusesThatHaveNoClaims() {
        when(userRepository.count()).thenReturn(1L);
        when(claimRepository.count()).thenReturn(1L);
        when(claimRepository.countGroupedByStatus()).thenReturn(Map.of(ClaimStatus.SUBMITTED, 1L));

        assertThat(run().claimsByStatus()).doesNotContainKeys(ClaimStatus.CLOSED, ClaimStatus.REJECTED);
    }
}
