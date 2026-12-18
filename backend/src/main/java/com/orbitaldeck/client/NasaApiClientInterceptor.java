package com.orbitaldeck.client;

import com.orbitaldeck.config.AppProperties;
import com.orbitaldeck.exception.UpstreamRateLimitException;
import com.orbitaldeck.exception.UpstreamServiceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.support.HttpRequestWrapper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.URI;

@Component
public class NasaApiClientInterceptor implements ClientHttpRequestInterceptor {

    private static final long DEFAULT_RETRY_AFTER_SECONDS = 60L;

    private final AppProperties appProperties;

    public NasaApiClientInterceptor(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @Override
    public ClientHttpResponse intercept(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution
    ) throws IOException {
        URI decoratedUri = UriComponentsBuilder.fromUri(request.getURI())
                .replaceQueryParam("api_key", appProperties.nasa().apiKey())
                .build(true)
                .toUri();

        HttpRequest decoratedRequest = new HttpRequestWrapper(request) {
            @Override
            public URI getURI() {
                return decoratedUri;
            }
        };

        ClientHttpResponse response = execution.execute(decoratedRequest, body);
        HttpStatusCode statusCode = response.getStatusCode();

        if (statusCode.value() == HttpStatus.TOO_MANY_REQUESTS.value()) {
            long retryAfter = parseRetryAfterSeconds(response.getHeaders());
            response.close();
            throw new UpstreamRateLimitException(
                    "NASA API quota reached. Try again in " + formatRetryDuration(retryAfter) + ".",
                    retryAfter
            );
        }

        if (statusCode.is5xxServerError()) {
            response.close();
            throw new UpstreamServiceException(
                    "NASA upstream returned status " + statusCode.value(),
                    statusCode
            );
        }

        return response;
    }

    public static String formatRetryDuration(long retryAfterSeconds) {
        long seconds = retryAfterSeconds > 0 ? retryAfterSeconds : DEFAULT_RETRY_AFTER_SECONDS;
        if (seconds < 60) {
            return seconds + "s";
        }
        if (seconds < 3600) {
            long mins = seconds / 60;
            long rem = seconds % 60;
            return rem > 0 ? mins + "m " + rem + "s" : mins + "m";
        }
        long totalMinutes = Math.round(seconds / 60.0);
        long hours = totalMinutes / 60;
        long mins = totalMinutes % 60;
        return mins > 0 ? hours + "h " + mins + "m" : hours + "h";
    }

    static long parseRetryAfterSeconds(HttpHeaders headers) {
        if (headers == null) {
            return DEFAULT_RETRY_AFTER_SECONDS;
        }
        String raw = headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (raw == null || raw.isBlank()) {
            return DEFAULT_RETRY_AFTER_SECONDS;
        }
        try {
            long parsed = Long.parseLong(raw.trim());
            return parsed > 0 ? parsed : DEFAULT_RETRY_AFTER_SECONDS;
        } catch (NumberFormatException ex) {
            return DEFAULT_RETRY_AFTER_SECONDS;
        }
    }
}
