package com.example.demo.application.auth;

import com.example.demo.application.auth.ClaimsServicePort.UserRecord;
import com.example.demo.application.auth.KeycloakTokenPort.TokenResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.UUID;

import static com.example.demo.support.TestTokens.aToken;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("LoginUseCaseImpl")
class LoginUseCaseImplTest {

    private static final String EMAIL = "claimant@demo.com";
    private static final String PASSWORD = "Claimant123!";
    private static final String REFRESH_TOKEN = "refresh-token";
    private static final int TOKEN_LIFETIME_SECONDS = 300;

    @Mock private KeycloakTokenPort keycloak;
    @Mock private ClaimsServicePort claimsService;

    private LoginUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new LoginUseCaseImpl(keycloak, claimsService, new ObjectMapper());
    }

    private LoginResult loginWith(String accessToken) {
        when(keycloak.getTokens(EMAIL, PASSWORD))
                .thenReturn(new TokenResponse(accessToken, REFRESH_TOKEN, TOKEN_LIFETIME_SECONDS, TOKEN_LIFETIME_SECONDS));
        return useCase.login(new LoginCommand(EMAIL, PASSWORD));
    }

    private static UserRecord storedUser(UUID id, String role) {
        return new UserRecord(id, EMAIL, "Claire Claimant", role, OffsetDateTime.now());
    }

    @Nested
    @DisplayName("for a user already known to the claims service")
    class ExistingUser {

        @Test
        void returnsBothTokensAndTheStoredProfile() {
            UUID userId = UUID.randomUUID();
            String token = aToken().withSubject(userId).withRealmRoles("claimant").build();
            when(claimsService.getUser(userId)).thenReturn(storedUser(userId, "CLAIMANT"));

            LoginResult result = loginWith(token);

            assertThat(result.accessToken()).isEqualTo(token);
            assertThat(result.refreshToken()).isEqualTo(REFRESH_TOKEN);
            assertThat(result.userId()).isEqualTo(userId);
            assertThat(result.email()).isEqualTo(EMAIL);
            assertThat(result.role()).isEqualTo("CLAIMANT");
        }

        @Test
        void doesNotProvisionTheUserAgain() {
            UUID userId = UUID.randomUUID();
            when(claimsService.getUser(userId)).thenReturn(storedUser(userId, "CLAIMANT"));

            loginWith(aToken().withSubject(userId).build());

            verify(claimsService, never()).createUser(any(), anyString(), anyString(), anyString());
        }
    }

    @Nested
    @DisplayName("for a first-time user (auto-provisioning)")
    class FirstTimeUser {

        private final UUID userId = UUID.randomUUID();

        @BeforeEach
        void claimsServiceDoesNotKnowTheUser() {
            when(claimsService.getUser(userId)).thenThrow(new IllegalStateException("not found"));
        }

        @ParameterizedTest(name = "realm roles [{0}] are provisioned as {1}")
        @CsvSource({"admin,ADMIN", "claimant,CLAIMANT", "'admin,claimant',ADMIN", "offline_access,CLAIMANT"})
        void provisionsTheUserWithTheRoleDerivedFromTheToken(String roles, String expectedRole) {
            String token = aToken().withSubject(userId).withRealmRoles(roles.split(",")).build();
            when(claimsService.createUser(userId, EMAIL, "Claire Claimant", expectedRole))
                    .thenReturn(storedUser(userId, expectedRole));

            LoginResult result = loginWith(token);

            assertThat(result.role()).isEqualTo(expectedRole);
        }

        @Test
        void defaultsToClaimantWhenTheTokenHasNoRealmAccessClaim() {
            String token = aToken().withSubject(userId).withoutRealmAccess().build();
            when(claimsService.createUser(userId, EMAIL, "Claire Claimant", "CLAIMANT"))
                    .thenReturn(storedUser(userId, "CLAIMANT"));

            assertThat(loginWith(token).role()).isEqualTo("CLAIMANT");
        }

        @Test
        void defaultsToClaimantWhenRealmAccessCarriesNoRoles() {
            String token = aToken().withSubject(userId).withRealmAccessWithoutRoles().build();
            when(claimsService.createUser(userId, EMAIL, "Claire Claimant", "CLAIMANT"))
                    .thenReturn(storedUser(userId, "CLAIMANT"));

            assertThat(loginWith(token).role()).isEqualTo("CLAIMANT");
        }

        @Test
        void fallsBackToThePreferredUsernameWhenTheTokenHasNoName() {
            String token = aToken().withSubject(userId).withoutName().withPreferredUsername("claire.c").build();
            when(claimsService.createUser(userId, EMAIL, "claire.c", "CLAIMANT"))
                    .thenReturn(storedUser(userId, "CLAIMANT"));

            loginWith(token);

            verify(claimsService).createUser(userId, EMAIL, "claire.c", "CLAIMANT");
        }
    }

    @Nested
    @DisplayName("when credentials or tokens are bad")
    class BadInput {

        @Test
        void propagatesAKeycloakAuthenticationFailure() {
            when(keycloak.getTokens(EMAIL, PASSWORD)).thenThrow(new InvalidCredentialsException());

            assertThatThrownBy(() -> useCase.login(new LoginCommand(EMAIL, PASSWORD)))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        @Test
        void rejectsAnAccessTokenThatIsNotThreeDotSeparatedParts() {
            assertThatThrownBy(() -> loginWith("not-a-jwt")).isInstanceOf(InvalidCredentialsException.class);
        }

        /**
         * BUG F-4. A payload that is not valid Base64URL makes {@code Base64.Decoder} throw
         * {@code IllegalArgumentException}, which is not translated, so the API answers 500 instead of 401.
         */
        @Test
        @Disabled("F-4: malformed Base64 payload escapes as IllegalArgumentException (HTTP 500) instead of InvalidCredentialsException")
        void shouldRejectAPayloadThatIsNotBase64() {
            assertThatThrownBy(() -> loginWith("header.@@@not-base64@@@.signature"))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        /** BUG F-4b. A token without a {@code sub} claim surfaces as a NullPointerException. */
        @Test
        @Disabled("F-4b: missing 'sub' claim escapes as NullPointerException (HTTP 500) instead of InvalidCredentialsException")
        void shouldRejectATokenWithoutASubject() {
            assertThatThrownBy(() -> loginWith(aToken().withoutSubject().build()))
                    .isInstanceOf(InvalidCredentialsException.class);
        }
    }
}
