package com.orbitaldeck.security;

import com.orbitaldeck.config.AuthRateLimitProperties;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class AuthRateLimiterTest {

    @Test
    void allowsUpToLimitRejectsNextWithRetryAfterAndResetsAfterWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-21T19:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(new AuthRateLimitProperties(true, 3, 60L), clock);

        assertThat(limiter.tryAcquire("203.0.113.10").allowed()).isTrue();
        clock.advanceSeconds(10);
        assertThat(limiter.tryAcquire("203.0.113.10").allowed()).isTrue();
        clock.advanceSeconds(10);
        assertThat(limiter.tryAcquire("203.0.113.10").allowed()).isTrue();

        AuthRateLimiter.RateLimitResult rejected = limiter.tryAcquire("203.0.113.10");
        assertThat(rejected.allowed()).isFalse();
        assertThat(rejected.retryAfterSeconds()).isEqualTo(40L);

        // Separate IP stays unaffected
        assertThat(limiter.tryAcquire("203.0.113.11").allowed()).isTrue();

        // Advance past the oldest entry's 60s window
        clock.advanceSeconds(41);
        assertThat(limiter.tryAcquire("203.0.113.10").allowed()).isTrue();
    }

    @Test
    void filterReturnsRfc9457TooManyRequestsUsingForwardedForIp() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-21T19:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(new AuthRateLimitProperties(true, 1, 60L), clock);
        AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter, new ObjectMapper());

        MockHttpServletRequest firstReq = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        firstReq.addHeader("X-Forwarded-For", "198.51.100.42, 172.18.0.5");
        MockHttpServletResponse firstResp = new MockHttpServletResponse();
        AtomicBoolean firstContinued = new AtomicBoolean(false);
        FilterChain firstChain = (req, res) -> firstContinued.set(true);

        filter.doFilter(firstReq, firstResp, firstChain);
        assertThat(firstContinued.get()).isTrue();
        assertThat(firstResp.getStatus()).isEqualTo(HttpStatus.OK.value());

        MockHttpServletRequest secondReq = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        secondReq.addHeader("X-Forwarded-For", "198.51.100.42, 172.18.0.5");
        MockHttpServletResponse secondResp = new MockHttpServletResponse();
        AtomicBoolean secondContinued = new AtomicBoolean(false);
        FilterChain secondChain = (req, res) -> secondContinued.set(true);

        filter.doFilter(secondReq, secondResp, secondChain);
        assertThat(secondContinued.get()).isFalse();
        assertThat(secondResp.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
        assertThat(secondResp.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("60");
        assertThat(secondResp.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(secondResp.getContentType()).containsIgnoringCase("charset=UTF-8");
        assertThat(secondResp.getContentAsString()).contains("\"retryAfter\":60");
    }

    @Test
    void filterSkipsAuthMeAndNonAuthEndpoints() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-21T19:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(new AuthRateLimitProperties(true, 1, 60L), clock);
        AuthRateLimitFilter filter = new AuthRateLimitFilter(limiter, new ObjectMapper());

        assertThat(filter.shouldNotFilter(new MockHttpServletRequest("GET", "/api/v1/auth/me"))).isTrue();
        assertThat(filter.shouldNotFilter(new MockHttpServletRequest("GET", "/api/v1/asteroids/feed"))).isTrue();
        assertThat(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/v1/auth/login"))).isFalse();
        assertThat(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/v1/auth/register"))).isFalse();
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant initial) {
            this.instant = initial;
        }

        void advanceSeconds(long seconds) {
            this.instant = this.instant.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
