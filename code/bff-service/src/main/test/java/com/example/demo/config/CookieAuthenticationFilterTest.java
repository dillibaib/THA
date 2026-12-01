package com.example.demo.config;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CookieAuthenticationFilter")
class CookieAuthenticationFilterTest {

    private static final String ACCESS_COOKIE = "access_token";
    private static final String TOKEN = "jwt-from-cookie";

    private final CookieAuthenticationFilter filter = new CookieAuthenticationFilter();
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/claims");

    private HttpServletRequest requestSeenByTheNextFilter() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return (HttpServletRequest) chain.getRequest();
    }

    @Test
    void promotesTheAccessTokenCookieToABearerAuthorizationHeader() throws Exception {
        request.setCookies(new Cookie(ACCESS_COOKIE, TOKEN));

        assertThat(requestSeenByTheNextFilter().getHeader("Authorization")).isEqualTo("Bearer " + TOKEN);
    }

    @Test
    void answersToAnyCaseOfTheHeaderName() throws Exception {
        request.setCookies(new Cookie(ACCESS_COOKIE, TOKEN));

        assertThat(requestSeenByTheNextFilter().getHeader("authorization")).isEqualTo("Bearer " + TOKEN);
    }

    @Test
    void leavesAnExplicitAuthorizationHeaderUntouched() throws Exception {
        request.addHeader("Authorization", "Bearer explicit-header-token");
        request.setCookies(new Cookie(ACCESS_COOKIE, TOKEN));

        assertThat(requestSeenByTheNextFilter().getHeader("Authorization")).isEqualTo("Bearer explicit-header-token");
    }

    @Test
    void addsNothingWhenThereAreNoCookies() throws Exception {
        assertThat(requestSeenByTheNextFilter().getHeader("Authorization")).isNull();
    }

    @Test
    void ignoresUnrelatedCookies() throws Exception {
        request.setCookies(new Cookie("refresh_token", "refresh"), new Cookie("theme", "dark"));

        assertThat(requestSeenByTheNextFilter().getHeader("Authorization")).isNull();
    }

    @Test
    void doesNotDisturbOtherHeaders() throws Exception {
        request.addHeader("X-Correlation-Id", "abc-123");
        request.setCookies(new Cookie(ACCESS_COOKIE, TOKEN));

        assertThat(requestSeenByTheNextFilter().getHeader("X-Correlation-Id")).isEqualTo("abc-123");
    }
}
