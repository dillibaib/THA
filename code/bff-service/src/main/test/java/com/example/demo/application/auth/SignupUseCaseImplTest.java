package com.example.demo.application.auth;

import com.example.demo.application.auth.ClaimsServicePort.UserRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SignupUseCaseImpl")
class SignupUseCaseImplTest {

    private static final String EMAIL = "new.user@demo.com";
    private static final String PASSWORD = "Str0ngPassword";
    private static final String NAME = "New User";
    private static final String DEFAULT_ROLE = "CLAIMANT";

    @Mock private KeycloakAdminPort keycloakAdmin;
    @Mock private ClaimsServicePort claimsService;
    @InjectMocks private SignupUseCaseImpl useCase;

    private final SignupCommand command = new SignupCommand(EMAIL, PASSWORD, NAME);

    @Test
    void createsTheIdentityThenMirrorsItIntoTheClaimsServiceUnderTheSameId() {
        UUID keycloakId = UUID.randomUUID();
        OffsetDateTime createdAt = OffsetDateTime.now();
        when(keycloakAdmin.createUser(EMAIL, PASSWORD, NAME, DEFAULT_ROLE)).thenReturn(keycloakId);
        when(claimsService.createUser(keycloakId, EMAIL, NAME, DEFAULT_ROLE))
                .thenReturn(new UserRecord(keycloakId, EMAIL, NAME, DEFAULT_ROLE, createdAt));

        SignupResult result = useCase.signup(command);

        assertThat(result.userId()).isEqualTo(keycloakId);
        assertThat(result.email()).isEqualTo(EMAIL);
        assertThat(result.role()).isEqualTo(DEFAULT_ROLE);
        assertThat(result.createdAt()).isEqualTo(createdAt);
    }

    @Test
    void alwaysRegistersNewUsersAsClaimantsNeverAsAdmins() {
        UUID keycloakId = UUID.randomUUID();
        when(keycloakAdmin.createUser(EMAIL, PASSWORD, NAME, DEFAULT_ROLE)).thenReturn(keycloakId);
        when(claimsService.createUser(keycloakId, EMAIL, NAME, DEFAULT_ROLE))
                .thenReturn(new UserRecord(keycloakId, EMAIL, NAME, DEFAULT_ROLE, OffsetDateTime.now()));

        useCase.signup(command);

        verify(keycloakAdmin).createUser(EMAIL, PASSWORD, NAME, DEFAULT_ROLE);
    }

    @Test
    void doesNotTouchTheClaimsServiceWhenTheEmailIsAlreadyRegistered() {
        when(keycloakAdmin.createUser(EMAIL, PASSWORD, NAME, DEFAULT_ROLE))
                .thenThrow(new UserAlreadyExistsException(EMAIL));

        assertThatThrownBy(() -> useCase.signup(command)).isInstanceOf(UserAlreadyExistsException.class);

        verifyNoInteractions(claimsService);
    }

    /**
     * Characterisation of finding F-5: the two writes are not atomic. If the claims service fails
     * after Keycloak succeeded, the exception propagates and nothing removes the Keycloak user, leaving
     * an identity that can log in (and is then auto-provisioned) but whose signup the caller was told failed.
     */
    @Test
    void surfacesAClaimsServiceFailureWithoutCompensatingTheCreatedIdentity() {
        UUID keycloakId = UUID.randomUUID();
        when(keycloakAdmin.createUser(EMAIL, PASSWORD, NAME, DEFAULT_ROLE)).thenReturn(keycloakId);
        when(claimsService.createUser(keycloakId, EMAIL, NAME, DEFAULT_ROLE))
                .thenThrow(new IllegalStateException("claims-service down"));

        assertThatThrownBy(() -> useCase.signup(command)).isInstanceOf(IllegalStateException.class);

        verify(keycloakAdmin).createUser(EMAIL, PASSWORD, NAME, DEFAULT_ROLE);
    }
}
