package com.example.demo.domain.claim;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Stream;

import static com.example.demo.domain.claim.ClaimStatus.APPROVED;
import static com.example.demo.domain.claim.ClaimStatus.CLOSED;
import static com.example.demo.domain.claim.ClaimStatus.REJECTED;
import static com.example.demo.domain.claim.ClaimStatus.SUBMITTED;
import static com.example.demo.domain.claim.ClaimStatus.UNDER_REVIEW;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ClaimStatus workflow")
class ClaimStatusTest {

    private static Stream<Arguments> allowedTransitions() {
        return Stream.of(
                Arguments.of(SUBMITTED, Set.of(UNDER_REVIEW, REJECTED)),
                Arguments.of(UNDER_REVIEW, Set.of(APPROVED, REJECTED, SUBMITTED)),
                Arguments.of(APPROVED, Set.of(CLOSED)),
                Arguments.of(REJECTED, Set.of(CLOSED)),
                Arguments.of(CLOSED, Set.<ClaimStatus>of())
        );
    }

    @ParameterizedTest(name = "{0} may move to exactly {1}")
    @MethodSource("allowedTransitions")
    void permitsExactlyTheDocumentedTransitions(ClaimStatus from, Set<ClaimStatus> allowed) {
        Set<ClaimStatus> actuallyAllowed = EnumSet.noneOf(ClaimStatus.class);
        for (ClaimStatus target : ClaimStatus.values()) {
            if (from.canTransitionTo(target)) {
                actuallyAllowed.add(target);
            }
        }

        assertThat(actuallyAllowed).containsExactlyInAnyOrderElementsOf(allowed);
    }

    @ParameterizedTest(name = "{0} cannot transition to itself")
    @MethodSource("com.example.demo.domain.claim.ClaimStatusTest#everyStatus")
    void neverAllowsATransitionToTheSameStatus(ClaimStatus status) {
        assertThat(status.canTransitionTo(status)).isFalse();
    }

    static Stream<ClaimStatus> everyStatus() {
        return Stream.of(ClaimStatus.values());
    }
}
