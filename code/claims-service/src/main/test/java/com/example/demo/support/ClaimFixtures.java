package com.example.demo.support;

import com.example.demo.domain.claim.Claim;
import com.example.demo.domain.claim.ClaimStatus;
import com.example.demo.user.domain.Email;
import com.example.demo.user.domain.User;
import com.example.demo.user.domain.UserId;
import com.example.demo.user.domain.UserRole;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Shared test data. Every factory returns a <em>valid</em> object; tests override only the
 * field that is relevant to the behaviour under test.
 */
public final class ClaimFixtures {

    public static final String VALID_LOCATION = "123 Main Street, Springfield";
    public static final String VALID_DESCRIPTION = "Rear-ended at a traffic light";
    public static final BigDecimal VALID_AMOUNT = new BigDecimal("2500.00");

    private ClaimFixtures() {
    }

    public static ClaimBuilder aClaim() {
        return new ClaimBuilder();
    }

    public static User aUser(UserRole role) {
        return new User(UserId.generate(), "Test User", Email.of("user@example.com"), role, Instant.now());
    }

    public static User aUser(UUID id, UserRole role) {
        return new User(UserId.of(id), "Test User", Email.of("user@example.com"), role, Instant.now());
    }

    public static String repeat(char character, int times) {
        return String.valueOf(character).repeat(times);
    }

    public static final class ClaimBuilder {
        private UUID claimId = UUID.randomUUID();
        private UUID userId = UUID.randomUUID();
        private LocalDate incidentDate = LocalDate.now().minusDays(1);
        private String location = VALID_LOCATION;
        private String description = VALID_DESCRIPTION;
        private BigDecimal amount = VALID_AMOUNT;

        public ClaimBuilder withClaimId(UUID value) {
            this.claimId = value;
            return this;
        }

        public ClaimBuilder withUserId(UUID value) {
            this.userId = value;
            return this;
        }

        public ClaimBuilder withIncidentDate(LocalDate value) {
            this.incidentDate = value;
            return this;
        }

        public ClaimBuilder withLocation(String value) {
            this.location = value;
            return this;
        }

        public ClaimBuilder withDescription(String value) {
            this.description = value;
            return this;
        }

        public ClaimBuilder withAmount(BigDecimal value) {
            this.amount = value;
            return this;
        }

        /** A freshly submitted claim (status SUBMITTED, one ClaimSubmitted event pending). */
        public Claim build() {
            return new Claim(claimId, userId, incidentDate, location, description, amount);
        }

        /** A persisted claim in the requested status, with no pending events (as loaded from the DB). */
        public Claim buildInStatus(ClaimStatus status) {
            Instant now = Instant.now();
            return Claim.reconstitute(claimId, userId, incidentDate, location, description, amount, status, now, now);
        }
    }
}
