package com.orbitaldeck.client;

import com.orbitaldeck.config.AppProperties;
import com.orbitaldeck.exception.UpstreamRateLimitException;
import com.orbitaldeck.exception.UpstreamServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NasaApiClientInterceptorTest {

    private NasaApiClientInterceptor interceptor;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties(
                new AppProperties.Nasa("TEST_KEY_123"),
                new AppProperties.Jwt("secret", 3600_000L),
                new AppProperties.Mars("fallback"),
                new AppProperties.Cors(List.of("http://localhost:4200"))
        );
        interceptor = new NasaApiClientInterceptor(properties);
    }

    @Test
    void appendsApiKeyWhilePreservingExistingQueryParams() throws IOException {
        MockClientHttpRequest request = new MockClientHttpRequest(
                HttpMethod.GET,
                URI.create("https://api.nasa.gov/planetary/apod?date=2026-12-01")
        );
        AtomicReference<HttpRequest> forwarded = new AtomicReference<>();
        ClientHttpRequestExecution execution = (req, body) -> {
            forwarded.set(req);
            return new MockClientHttpResponse(new byte[0], HttpStatus.OK);
        };

        ClientHttpResponse response = interceptor.intercept(request, new byte[0], execution);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(forwarded.get().getURI().toString())
                .isEqualTo("https://api.nasa.gov/planetary/apod?date=2026-12-01&api_key=TEST_KEY_123");
    }

    @Test
    void translates429IntoUpstreamRateLimitExceptionWithRetryAfter() {
        MockClientHttpRequest request = new MockClientHttpRequest(
                HttpMethod.GET,
                URI.create("https://api.nasa.gov/planetary/apod")
        );
        ClientHttpRequestExecution execution = (req, body) -> {
            MockClientHttpResponse mockResponse = new MockClientHttpResponse(
                    new byte[0],
                    HttpStatus.TOO_MANY_REQUESTS
            );
            mockResponse.getHeaders().add(HttpHeaders.RETRY_AFTER, "42");
            return mockResponse;
        };

        assertThatThrownBy(() -> interceptor.intercept(request, new byte[0], execution))
                .isInstanceOf(UpstreamRateLimitException.class)
                .satisfies(ex -> {
                    UpstreamRateLimitException rateEx = (UpstreamRateLimitException) ex;
                    assertThat(rateEx.getRetryAfterSeconds()).isEqualTo(42L);
                    assertThat(rateEx.getMessage()).isEqualTo("NASA API quota reached. Try again in 42s.");
                });
    }

    @Test
    void formatsLongRetryAfterDurationsWithoutRawSecondsInCopy() {
        assertThat(NasaApiClientInterceptor.formatRetryDuration(18060L)).isEqualTo("5h 1m");
        assertThat(NasaApiClientInterceptor.formatRetryDuration(60L)).isEqualTo("1m");
        assertThat(NasaApiClientInterceptor.formatRetryDuration(42L)).isEqualTo("42s");

        MockClientHttpRequest request = new MockClientHttpRequest(
                HttpMethod.GET,
                URI.create("https://api.nasa.gov/planetary/apod")
        );
        ClientHttpRequestExecution execution = (req, body) -> {
            MockClientHttpResponse mockResponse = new MockClientHttpResponse(
                    new byte[0],
                    HttpStatus.TOO_MANY_REQUESTS
            );
            mockResponse.getHeaders().add(HttpHeaders.RETRY_AFTER, "18060");
            return mockResponse;
        };

        assertThatThrownBy(() -> interceptor.intercept(request, new byte[0], execution))
                .isInstanceOf(UpstreamRateLimitException.class)
                .satisfies(ex -> {
                    UpstreamRateLimitException rateEx = (UpstreamRateLimitException) ex;
                    assertThat(rateEx.getRetryAfterSeconds()).isEqualTo(18060L);
                    assertThat(rateEx.getMessage()).isEqualTo("NASA API quota reached. Try again in 5h 1m.");
                    assertThat(rateEx.getMessage()).doesNotContain("18060");
                });
    }

    @Test
    void translates5xxIntoUpstreamServiceException() {
        MockClientHttpRequest request = new MockClientHttpRequest(
                HttpMethod.GET,
                URI.create("https://api.nasa.gov/neo/rest/v1/feed")
        );
        ClientHttpRequestExecution execution = (req, body) ->
                new MockClientHttpResponse(new byte[0], HttpStatus.BAD_GATEWAY);

        assertThatThrownBy(() -> interceptor.intercept(request, new byte[0], execution))
                .isInstanceOf(UpstreamServiceException.class)
                .satisfies(ex -> assertThat(((UpstreamServiceException) ex).getUpstreamStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
    }
}
