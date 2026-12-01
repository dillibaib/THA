package com.example.demo.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Builds structurally valid (but unsigned) JWTs. The BFF only decodes the payload of tokens it
 * has just received from Keycloak, so a signature is irrelevant for these unit tests.
 */
public final class TestTokens {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String HEADER = "{\"alg\":\"none\",\"typ\":\"JWT\"}";

    private TestTokens() {
    }

    public static Builder aToken() {
        return new Builder();
    }

    public static final class Builder {
        private final Map<String, Object> claims = new LinkedHashMap<>();

        private Builder() {
            claims.put("sub", UUID.randomUUID().toString());
            claims.put("email", "claimant@demo.com");
            claims.put("preferred_username", "claimant@demo.com");
            claims.put("name", "Claire Claimant");
        }

        public Builder withSubject(UUID subject) {
            claims.put("sub", subject.toString());
            return this;
        }

        public Builder withEmail(String email) {
            claims.put("email", email);
            return this;
        }

        public Builder withoutName() {
            claims.remove("name");
            return this;
        }

        public Builder withPreferredUsername(String username) {
            claims.put("preferred_username", username);
            return this;
        }

        public Builder withRealmRoles(String... roles) {
            claims.put("realm_access", Map.of("roles", List.of(roles)));
            return this;
        }

        public Builder withoutRealmAccess() {
            claims.remove("realm_access");
            return this;
        }

        public Builder withRealmAccessWithoutRoles() {
            claims.put("realm_access", Map.of());
            return this;
        }

        public Builder withoutSubject() {
            claims.remove("sub");
            return this;
        }

        public String build() {
            try {
                return encode(HEADER) + "." + encode(MAPPER.writeValueAsString(claims)) + ".signature";
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException(exception);
            }
        }

        private static String encode(String value) {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
        }
    }
}
