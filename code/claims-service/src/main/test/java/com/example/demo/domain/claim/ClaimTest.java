package com.example.demo.domain.claim;

import com.example.demo.domain.claim.events.ClaimStatusChanged;
import com.example.demo.domain.claim.events.ClaimSubmitted;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static com.example.demo.support.ClaimFixtures.aClaim;
import static com.example.demo.support.ClaimFixtures.repeat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Claim aggregate")
class ClaimTest {

    private static final int MIN_DESCRIPTION = 10;
    private static final int MAX_DESCRIPTION = 1000;

    @Nested
    @DisplayName("when submitted")
    class WhenSubmitted {

        @Test
        void startsInSubmittedStatus() {
            assertThat(aClaim().build().getStatus()).isEqualTo(ClaimStatus.SUBMITTED);
        }

        @Test
        void raisesExactlyOneClaimSubmittedEventDescribingTheClaim() {
            UUID claimId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            Claim claim = aClaim().withClaimId(claimId).withUserId(userId).build();

            assertThat(claim.getDomainEvents()).singleElement().isInstanceOfSatisfying(ClaimSubmitted.class, event -> {
                assertThat(event.claimId()).isEqualTo(claimId);
                assertThat(event.userId()).isEqualTo(userId);
                assertThat(event.claimAmount()).isEqualByComparingTo(claim.getClaimAmount());
                assertThat(event.incidentDate()).isEqualTo(claim.getIncidentDate());
            });
        }

        @Test
        void trimsSurroundingWhitespaceFromTextFields() {
            Claim claim = aClaim()
                    .withLocation("   123 Main Street   ")
                    .withDescription("   Rear-ended at a light   ")
                    .build();

            assertThat(claim.getIncidentLocation()).isEqualTo("123 Main Street");
            assertThat(claim.getDescription()).isEqualTo("Rear-ended at a light");
        }

        @Test
        void exposesAnImmutableCopyOfItsEvents() {
            Claim claim = aClaim().build();

            assertThatThrownBy(() -> claim.getDomainEvents().clear())
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        void forgetsPendingEventsOnceCleared() {
            Claim claim = aClaim().build();

            claim.clearEvents();

            assertThat(claim.getDomainEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("incident date")
    class IncidentDate {

        @Test
        void acceptsToday() {
            assertThatCode(() -> aClaim().withIncidentDate(LocalDate.now()).build()).doesNotThrowAnyException();
        }

        @Test
        void rejectsTomorrow() {
            assertThatThrownBy(() -> aClaim().withIncidentDate(LocalDate.now().plusDays(1)).build())
                    .isInstanceOf(InvalidClaimException.class)
                    .hasMessageContaining("future");
        }
    }

    @Nested
    @DisplayName("description length")
    class DescriptionLength {

        @ParameterizedTest(name = "{0} characters is accepted")
        @CsvSource({"10", "11", "999", "1000"})
        void acceptsLengthsInsideTheBoundary(int length) {
            assertThatCode(() -> aClaim().withDescription(repeat('d', length)).build()).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0} characters is rejected")
        @CsvSource({"0", "1", "9", "1001", "5000"})
        void rejectsLengthsOutsideTheBoundary(int length) {
            assertThatThrownBy(() -> aClaim().withDescription(repeat('d', length)).build())
                    .isInstanceOf(InvalidClaimException.class)
                    .hasMessageContaining("Description");
        }

        @Test
        void measuresLengthAfterTrimming() {
            String paddedButTooShort = "  " + repeat('d', MIN_DESCRIPTION - 1) + "  ";

            assertThatThrownBy(() -> aClaim().withDescription(paddedButTooShort).build())
                    .isInstanceOf(InvalidClaimException.class);
        }

        @Test
        void rejectsAWhitespaceOnlyDescription() {
            assertThatThrownBy(() -> aClaim().withDescription(repeat(' ', MAX_DESCRIPTION)).build())
                    .isInstanceOf(InvalidClaimException.class);
        }
    }

    @Nested
    @DisplayName("location length")
    class LocationLength {

        @ParameterizedTest(name = "{0} characters is accepted")
        @CsvSource({"5", "6", "199", "200"})
        void acceptsLengthsInsideTheBoundary(int length) {
            assertThatCode(() -> aClaim().withLocation(repeat('l', length)).build()).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0} characters is rejected")
        @CsvSource({"0", "4", "201"})
        void rejectsLengthsOutsideTheBoundary(int length) {
            assertThatThrownBy(() -> aClaim().withLocation(repeat('l', length)).build())
                    .isInstanceOf(InvalidClaimException.class)
                    .hasMessageContaining("location");
        }
    }

    @Nested
    @DisplayName("claim amount")
    class ClaimAmount {

        @ParameterizedTest(name = "{0} is accepted")
        @CsvSource({"0.01", "1", "999999.99", "1000000"})
        void acceptsAmountsInsideTheBoundary(String amount) {
            assertThatCode(() -> aClaim().withAmount(new BigDecimal(amount)).build()).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0} is rejected")
        @CsvSource({"0", "-0.01", "-1", "1000000.01", "99999999"})
        void rejectsAmountsOutsideTheBoundary(String amount) {
            assertThatThrownBy(() -> aClaim().withAmount(new BigDecimal(amount)).build())
                    .isInstanceOf(InvalidClaimException.class)
                    .hasMessageContaining("amount");
        }
    }

    @Nested
    @DisplayName("mandatory fields")
    class MandatoryFields {

        @Test
        void rejectsANullDescription() {
            assertThatThrownBy(() -> aClaim().withDescription(null).build())
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        void rejectsANullLocation() {
            assertThatThrownBy(() -> aClaim().withLocation(null).build())
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        void rejectsANullAmount() {
            assertThatThrownBy(() -> aClaim().withAmount(null).build())
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        void rejectsANullOwner() {
            assertThatThrownBy(() -> aClaim().withUserId(null).build())
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("status updates")
    class StatusUpdates {

        @Test
        void movesToTheNewStatusAndRecordsTheChange() {
            Claim claim = aClaim().buildInStatus(ClaimStatus.SUBMITTED);

            claim.updateStatus(ClaimStatus.UNDER_REVIEW);

            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.UNDER_REVIEW);
            assertThat(claim.getDomainEvents()).singleElement().isInstanceOfSatisfying(ClaimStatusChanged.class, event -> {
                assertThat(event.oldStatus()).isEqualTo(ClaimStatus.SUBMITTED);
                assertThat(event.newStatus()).isEqualTo(ClaimStatus.UNDER_REVIEW);
                assertThat(event.claimId()).isEqualTo(claim.getClaimId());
            });
        }

        @Test
        void refreshesTheUpdatedTimestamp() {
            Claim claim = aClaim().buildInStatus(ClaimStatus.SUBMITTED);
            var before = claim.getUpdatedAt();

            claim.updateStatus(ClaimStatus.REJECTED);

            assertThat(claim.getUpdatedAt()).isAfterOrEqualTo(before);
        }

        @ParameterizedTest(name = "{0} cannot jump straight to APPROVED")
        @EnumSource(value = ClaimStatus.class, names = {"SUBMITTED", "REJECTED", "CLOSED"})
        void refusesAnIllegalTransitionAndLeavesTheClaimUntouched(ClaimStatus from) {
            Claim claim = aClaim().buildInStatus(from);

            assertThatThrownBy(() -> claim.updateStatus(ClaimStatus.APPROVED))
                    .isInstanceOf(InvalidStatusTransitionException.class)
                    .hasMessageContaining(from.name())
                    .hasMessageContaining("APPROVED");

            assertThat(claim.getStatus()).isEqualTo(from);
            assertThat(claim.getDomainEvents()).isEmpty();
        }

        @Test
        void treatsClosedAsTerminal() {
            Claim claim = aClaim().buildInStatus(ClaimStatus.CLOSED);

            for (ClaimStatus target : ClaimStatus.values()) {
                assertThatThrownBy(() -> claim.updateStatus(target))
                        .isInstanceOf(InvalidStatusTransitionException.class);
            }
        }

        /**
         * Documents a quality concern (see TEST_STRATEGY.md, finding F-6): the event field is called
         * {@code changedBy} but carries the claim owner, not the admin who performed the change.
         */
        @Test
        void currentlyRecordsTheClaimOwnerAsChangedBy() {
            UUID owner = UUID.randomUUID();
            Claim claim = aClaim().withUserId(owner).buildInStatus(ClaimStatus.SUBMITTED);

            claim.updateStatus(ClaimStatus.UNDER_REVIEW);

            assertThat(claim.getDomainEvents()).singleElement().isInstanceOfSatisfying(ClaimStatusChanged.class,
                    event -> assertThat(event.changedBy()).isEqualTo(owner));
        }
    }

    @Nested
    @DisplayName("when reconstituted from persistence")
    class WhenReconstituted {

        @Test
        void bypassesValidationAndRaisesNoEvents() {
            Claim claim = aClaim()
                    .withDescription("short")
                    .withAmount(BigDecimal.TEN.negate())
                    .buildInStatus(ClaimStatus.APPROVED);

            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.APPROVED);
            assertThat(claim.getDomainEvents()).isEmpty();
        }
    }

}
