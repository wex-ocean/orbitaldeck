package com.orbitaldeck.client;

import com.orbitaldeck.exception.UpstreamRateLimitException;
import com.orbitaldeck.exception.UpstreamServiceException;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class EonetErrorInterceptor implements ClientHttpRequestInterceptor {

    @Override
    public ClientHttpResponse intercept(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution
    ) throws IOException {
        ClientHttpResponse response = execution.execute(request, body);
        HttpStatusCode statusCode = response.getStatusCode();

        if (statusCode.value() == HttpStatus.TOO_MANY_REQUESTS.value()) {
            long retryAfter = NasaApiClientInterceptor.parseRetryAfterSeconds(response.getHeaders());
            response.close();
            throw new UpstreamRateLimitException(
                    "EONET API rate limit exceeded. Please retry after " + retryAfter + " seconds.",
                    retryAfter
            );
        }

        if (statusCode.is5xxServerError()) {
            response.close();
            throw new UpstreamServiceException(
                    "EONET upstream returned status " + statusCode.value(),
                    statusCode
            );
        }

        return response;
    }
}
