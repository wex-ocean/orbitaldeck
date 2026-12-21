package com.orbitaldeck.service;

import com.orbitaldeck.cache.TelemetryCacheHelper;
import com.orbitaldeck.cache.TelemetryResilienceExecutor;
import com.orbitaldeck.client.NasaApodClient;
import com.orbitaldeck.dto.ApodDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.exception.BadRequestException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApodServiceTest {

    @Mock
    private NasaApodClient nasaApodClient;
    @Mock
    private TelemetryCacheHelper cacheHelper;
    @Mock
    private SnapshotService snapshotService;

    private ApodService apodService;

    @BeforeEach
    void setUp() {
        TelemetryResilienceExecutor resilienceExecutor = new TelemetryResilienceExecutor(
                CircuitBreakerRegistry.ofDefaults(),
                RetryRegistry.ofDefaults(),
                RateLimiterRegistry.ofDefaults()
        );
        apodService = new ApodService(nasaApodClient, cacheHelper, resilienceExecutor, snapshotService);
    }

    @Test
    void rejectsCombinedDateAndCountWithBadRequestException() {
        LocalDate date = LocalDate.of(2026, 12, 1);

        assertThatThrownBy(() -> apodService.getApod(date, 3))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("cannot be combined");
    }

    @Test
    void rejectsCountAboveTwentyFive() {
        assertThatThrownBy(() -> apodService.getApod(null, 26))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("1 and 25");
    }

    @Test
    @SuppressWarnings("unchecked")
    void mapsApodBasicImagePromotingHdUrlStrippingHtmlAndDefaultingAttribution() {
        LocalDate date = LocalDate.of(2026, 12, 21);
        when(cacheHelper.get(any(), any(), any())).thenReturn(Optional.empty());
        when(nasaApodClient.getApodByCode("261221")).thenReturn(Map.of(
                "date", "2026-12-21",
                "title", "NGC 1365: The Great Barred Spiral Galaxy",
                "explanation", "<strong>Explanation:</strong> Have you heard of <a href=\"https://example.com\">island universes</a>? &amp; galaxies&#8211;now.<br><br><strong>Tomorrow's image:</strong> what's next?",
                "media_type", "image",
                "url", "https://science.nasa.gov/image-article/apod-2026-december-21-ngc-1365/",
                "hdurl", "https://assets.science.nasa.gov/content/dam/science/cds/apod/apod/2026/december/NGC1365_Bayliss.jpg",
                "credit", "<b> Credit: </b> <a href=\"https://app.astrobin.com/u/mhb1989\">Michele Hernandez Bayliss</a>",
                "basic_html", "<html><body>huge html</body></html>"
        ));

        TelemetryEnvelope<List<ApodDto>> envelope = apodService.getApod(date, null);

        assertThat(envelope.stale()).isFalse();
        assertThat(envelope.source()).isEqualTo("APOD");
        assertThat(envelope.data()).hasSize(1);
        ApodDto dto = envelope.data().getFirst();
        assertThat(dto.url()).isEqualTo(
                "https://assets.science.nasa.gov/content/dam/science/cds/apod/apod/2026/december/NGC1365_Bayliss.jpg"
        );
        assertThat(dto.hdUrl()).isEqualTo(dto.url());
        assertThat(dto.explanation()).isEqualTo("Have you heard of island universes? & galaxies–now.");
        assertThat(dto.copyright()).isEqualTo("Michele Hernandez Bayliss");
        assertThat(dto.serviceVersion()).isEqualTo("wp-v2");

        ArgumentCaptor<Map<String, Object>> payloadCaptor = ArgumentCaptor.forClass(Map.class);
        verify(snapshotService).saveSnapshot(eq("APOD"), eq(date), payloadCaptor.capture());
        List<Map<String, Object>> savedItems = (List<Map<String, Object>>) payloadCaptor.getValue().get("items");
        assertThat(savedItems.getFirst()).doesNotContainKey("basic_html");
        assertThat(savedItems.getFirst().get("url")).isEqualTo(dto.hdUrl());
    }

    @Test
    void defaultsMissingAttributionToPublicDomainNasa() {
        LocalDate date = LocalDate.of(2026, 12, 1);
        when(cacheHelper.get(any(), any(), any())).thenReturn(Optional.empty());
        when(nasaApodClient.getApodByCode("261201")).thenReturn(Map.of(
                "date", "2026-12-01",
                "title", "Carina Nebula",
                "explanation", "Deep field view.",
                "media_type", "image",
                "url", "https://apod.nasa.gov/apod/image/carina.jpg"
        ));

        TelemetryEnvelope<List<ApodDto>> envelope = apodService.getApod(date, null);

        assertThat(envelope.stale()).isFalse();
        assertThat(envelope.data().getFirst().copyright()).isEqualTo("Public Domain (NASA)");
        assertThat(envelope.data().getFirst().url()).isEqualTo("https://apod.nasa.gov/apod/image/carina.jpg");
        verify(snapshotService).saveSnapshot(any(), any(), any());
    }

    @Test
    void extractsVideoSourceFromApodBasicHtmlWhenUrlIsArticlePermalink() {
        when(cacheHelper.get(any(), any(), any())).thenReturn(Optional.empty());
        when(nasaApodClient.getRecentApods(1, 2)).thenReturn(List.of(
                Map.of(
                        "date", "2026-12-09",
                        "title", "Gaia Exoplanets",
                        "explanation", "<strong>Explanation:</strong> Video demo.",
                        "media_type", "video",
                        "url", "https://science.nasa.gov/image-article/apod-2026-december-9-gaia/",
                        "hdurl", "https://assets.science.nasa.gov/poster_4K.jpg",
                        "basic_html", "<video><source src=\"https://assets.science.nasa.gov/gaia_4K.mp4\" type=\"video/mp4\"></video>"
                ),
                Map.of(
                        "date", "2026-12-08",
                        "title", "Direct YouTube Embed",
                        "explanation", "Direct video URL.",
                        "media_type", "video",
                        "url", "https://www.youtube.com/embed/abc123"
                )
        ));

        TelemetryEnvelope<List<ApodDto>> envelope = apodService.getApod(null, 2);

        assertThat(envelope.data()).hasSize(2);
        assertThat(envelope.data().get(0).mediaType()).isEqualTo("video");
        assertThat(envelope.data().get(0).url()).isEqualTo("https://assets.science.nasa.gov/gaia_4K.mp4");
        assertThat(envelope.data().get(0).hdUrl()).isEqualTo("https://assets.science.nasa.gov/poster_4K.jpg");
        assertThat(envelope.data().get(1).url()).isEqualTo("https://www.youtube.com/embed/abc123");
    }
}
