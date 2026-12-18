package com.orbitaldeck.client;

import com.orbitaldeck.exception.UpstreamRateLimitException;
import com.orbitaldeck.exception.UpstreamServiceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@Component
public class EonetErrorInterceptor implements ClientHttpRequestInterceptor {

    private static final MediaType JSON_UTF8 = new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8);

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
                    "EONET API quota reached. Try again in "
                            + NasaApiClientInterceptor.formatRetryDuration(retryAfter) + ".",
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

        if (statusCode.is2xxSuccessful()) {
            MediaType contentType = response.getHeaders().getContentType();
            if (contentType == null || !MediaType.APPLICATION_JSON.isCompatibleWith(contentType)) {
                return new JsonContentTypeResponseWrapper(response);
            }
        }

        return response;
    }

    private static final class JsonContentTypeResponseWrapper implements ClientHttpResponse {

        private final ClientHttpResponse delegate;
        private final HttpHeaders headers;

        private JsonContentTypeResponseWrapper(ClientHttpResponse delegate) {
            this.delegate = delegate;
            this.headers = new HttpHeaders();
            this.headers.putAll(delegate.getHeaders());
            this.headers.setContentType(JSON_UTF8);
        }

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return delegate.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return delegate.getStatusText();
        }

        @Override
        public void close() {
            delegate.close();
        }

        @Override
        public InputStream getBody() throws IOException {
            return delegate.getBody();
        }

        @Override
        public HttpHeaders getHeaders() {
            return headers;
        }
    }
}
