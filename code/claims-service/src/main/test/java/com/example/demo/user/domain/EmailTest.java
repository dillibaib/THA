package com.example.demo.user.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Email value object")
class EmailTest {

    @ParameterizedTest(name = "accepts \"{0}\"")
    @ValueSource(strings = {"admin@demo.com", "first.last@sub.example.co.uk", "user+tag@example.org", "a_b-c@x.io"})
    void acceptsWellFormedAddresses(String address) {
        assertThat(Email.of(address).value()).isEqualTo(address);
    }

    @ParameterizedTest(name = "rejects \"{0}\"")
    @ValueSource(strings = {"plainaddress", "@example.com", "user@", "user@example", "user@example.c",
            "user name@example.com", "user@@example.com", "user@exa mple.com"})
    void rejectsMalformedAddresses(String address) {
        assertThatThrownBy(() -> Email.of(address))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid email format");
    }

    @ParameterizedTest(name = "rejects blank value \"{0}\"")
    @ValueSource(strings = {"", " ", "   "})
    void rejectsBlankValues(String address) {
        assertThatThrownBy(() -> Email.of(address)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> Email.of(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void printsItsRawValue() {
        assertThat(Email.of("admin@demo.com")).hasToString("admin@demo.com");
    }

    /**
     * Documents finding F-8: equality is case-sensitive, so "A@x.com" and "a@x.com" are different
     * users here although mail providers (and Keycloak) treat them as the same mailbox.
     */
    @Test
    void currentlyTreatsDifferentlyCasedAddressesAsDistinct() {
        assertThat(Email.of("User@Example.com")).isNotEqualTo(Email.of("user@example.com"));
    }
}
