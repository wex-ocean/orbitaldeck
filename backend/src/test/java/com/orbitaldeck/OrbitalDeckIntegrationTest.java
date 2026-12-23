package com.orbitaldeck;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.orbitaldeck.auth.AuthResponse;
import com.orbitaldeck.auth.LoginRequest;
import com.orbitaldeck.auth.RegisterRequest;
import com.orbitaldeck.auth.UserProfileDto;
import com.orbitaldeck.domain.TelemetrySnapshot;
import com.orbitaldeck.dto.AcknowledgeAllAlertsResponse;
import com.orbitaldeck.dto.CreateWatchedEventRequest;
import com.orbitaldeck.dto.CreateWatchlistAsteroidRequest;
import com.orbitaldeck.dto.UpdateWatchlistAsteroidRequest;
import com.orbitaldeck.dto.WatchedEventDto;
import com.orbitaldeck.dto.WatchlistAlertDto;
import com.orbitaldeck.dto.WatchlistAlertInboxDto;
import com.orbitaldeck.dto.WatchlistAsteroidDto;
import com.orbitaldeck.repository.AppUserRepository;
import com.orbitaldeck.repository.TelemetrySnapshotRepository;
import com.orbitaldeck.repository.WatchedEonetEventRepository;
import com.orbitaldeck.repository.WatchlistAlertRepository;
import com.orbitaldeck.repository.WatchlistAsteroidRepository;
import com.orbitaldeck.security.AuthRateLimiter;
import com.orbitaldeck.service.WatchlistAlertEvaluator;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class OrbitalDeckIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("orbitaldeck")
            .withUsername("orbital")
            .withPassword("orbitaltest");

    @Container
    static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @RegisterExtension
    static final WireMockExtension nasaWireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @RegisterExtension
    static final WireMockExtension eonetWireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void registerDynamicProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));

        registry.add("spring.http.services.nasa.base-url", nasaWireMock::baseUrl);
        registry.add("spring.http.serviceclient.nasa.base-url", nasaWireMock::baseUrl);
        registry.add("spring.http.services.donki.base-url", nasaWireMock::baseUrl);
        registry.add("spring.http.serviceclient.donki.base-url", nasaWireMock::baseUrl);
        registry.add("spring.http.services.apod.base-url", nasaWireMock::baseUrl);
        registry.add("spring.http.serviceclient.apod.base-url", nasaWireMock::baseUrl);
        registry.add("spring.http.services.eonet.base-url", eonetWireMock::baseUrl);
        registry.add("spring.http.serviceclient.eonet.base-url", eonetWireMock::baseUrl);

        registry.add("app.nasa.api-key", () -> "WM_TEST_KEY");
        registry.add("app.jwt.secret", () -> "dGVzdC1qd3Qtc2VjcmV0LWZvci1vcmJpdGFsZGVjay1pbnRlZ3JhdGlvbi10ZXN0cw==");
        registry.add("app.scheduling.enabled", () -> "false");
    }

    @LocalServerPort
    private int port;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private RedisConnectionFactory redisConnectionFactory;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired
    private TelemetrySnapshotRepository snapshotRepository;

    @Autowired
    private WatchlistAlertRepository alertRepository;

    @Autowired
    private WatchlistAsteroidRepository watchlistAsteroidRepository;

    @Autowired
    private WatchedEonetEventRepository watchedEonetEventRepository;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private WatchlistAlertEvaluator watchlistAlertEvaluator;

    @Autowired
    private AuthRateLimiter authRateLimiter;

    private RestClient apiClient;

    @BeforeEach
    void setUp() {
        apiClient = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .build();
        nasaWireMock.resetAll();
        eonetWireMock.resetAll();
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            connection.serverCommands().flushDb();
        }
        circuitBreakerRegistry.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
        authRateLimiter.reset();
        alertRepository.deleteAll();
        watchlistAsteroidRepository.deleteAll();
        watchedEonetEventRepository.deleteAll();
        snapshotRepository.deleteAll();
        appUserRepository.deleteAll();
    }

    @Test
    void cachesRepeatedNeoWsAndEonetCallsAndFallsBackToSnapshotOnUpstream429() {
        nasaWireMock.stubFor(get(urlPathEqualTo("/neo/rest/v1/feed"))
                .withQueryParam("api_key", equalTo("WM_TEST_KEY"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                  "near_earth_objects": {
                                    "2026-12-01": [
                                      {
                                        "neo_reference_id": "3542519",
                                        "name": "(2010 PK9)",
                                        "is_potentially_hazardous_asteroid": true,
                                        "estimated_diameter": {
                                          "kilometers": {
                                            "estimated_diameter_min": 0.2,
                                            "estimated_diameter_max": 0.4
                                          }
                                        },
                                        "close_approach_data": [
                                          {
                                            "close_approach_date": "2026-12-01",
                                            "miss_distance": {
                                              "kilometers": "750000.0",
                                              "lunar": "1.95"
                                            }
                                          }
                                        ]
                                      }
                                    ]
                                  }
                                }
                                """)));

        eonetWireMock.stubFor(get(urlPathEqualTo("/api/v3/events/geojson"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                {
                                  "type": "FeatureCollection",
                                  "features": [
                                    {
                                      "type": "Feature",
                                      "geometry": { "type": "Point", "coordinates": [-120.5, 38.7] },
                                      "properties": {
                                        "id": "EONET_9001",
                                        "title": "Sierra Ridge Wildfire",
                                        "status": "open",
                                        "categories": [{ "id": "wildfires", "title": "Wildfires" }]
                                      }
                                    }
                                  ]
                                }
                                """)));

        // First + second calls: second must hit Redis, not WireMock
        Map<String, Object> firstFeed = apiClient.get()
                .uri("/api/v1/asteroids/feed?startDate=2026-12-01&endDate=2026-12-02")
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        Map<String, Object> secondFeed = apiClient.get()
                .uri("/api/v1/asteroids/feed?startDate=2026-12-01&endDate=2026-12-02")
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});

        assertThat(firstFeed).containsEntry("stale", false);
        assertThat(secondFeed).containsEntry("stale", false);
        nasaWireMock.verify(1, getRequestedFor(urlPathEqualTo("/neo/rest/v1/feed"))
                .withQueryParam("api_key", equalTo("WM_TEST_KEY")));

        apiClient.get().uri("/api/v1/earth-events?days=7").retrieve().toBodilessEntity();
        apiClient.get().uri("/api/v1/earth-events?days=7").retrieve().toBodilessEntity();
        eonetWireMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v3/events/geojson"))
                .withoutQueryParam("api_key"));

        // Delete key synchronously from Redis and simulate NASA 429 -> must fall back to PostgreSQL snapshot
        Cache neowsCache = Objects.requireNonNull(cacheManager.getCache("neows-feed-past"));
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            connection.keyCommands().del("neows-feed-past::2026-12-01:2026-12-02".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        assertThat(neowsCache.get("2026-12-01:2026-12-02")).isNull();
        nasaWireMock.resetMappings();
        nasaWireMock.stubFor(get(urlPathEqualTo("/neo/rest/v1/feed"))
                .willReturn(aResponse()
                        .withStatus(429)
                        .withHeader(HttpHeaders.RETRY_AFTER, "30")));

        Map<String, Object> fallbackFeed = apiClient.get()
                .uri("/api/v1/asteroids/feed?startDate=2026-12-01&endDate=2026-12-02")
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        assertThat(fallbackFeed).containsEntry("stale", true);
        assertThat(fallbackFeed).containsEntry("source", "NEOWS");
    }

    @Test
    void returns503ProblemDetailWithRetryAfterWhenUpstream429Or503HasNoSnapshotAndKeepsCircuitClosedOn429() {
        nasaWireMock.stubFor(get(urlPathEqualTo("/apod-basic/261201"))
                .willReturn(aResponse()
                        .withStatus(429)
                        .withHeader(HttpHeaders.RETRY_AFTER, "45")));

        for (int i = 0; i < 6; i++) {
            assertThatThrownBy(() -> apiClient.get()
                    .uri("/api/v1/apod?date=2026-12-01")
                    .retrieve()
                    .toBodilessEntity())
                    .isInstanceOf(HttpServerErrorException.ServiceUnavailable.class)
                    .satisfies(ex -> {
                        HttpServerErrorException serviceUnavailable = (HttpServerErrorException) ex;
                        assertThat(serviceUnavailable.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER))
                                .isEqualTo("45");
                        ProblemDetail problem = serviceUnavailable.getResponseBodyAs(ProblemDetail.class);
                        assertThat(problem).isNotNull();
                        assertThat(problem.getStatus()).isEqualTo(503);
                    });
        }
        assertThat(circuitBreakerRegistry.circuitBreaker("apod").getState())
                .isEqualTo(CircuitBreaker.State.CLOSED);
        nasaWireMock.verify(getRequestedFor(urlPathEqualTo("/apod-basic/261201"))
                .withoutQueryParam("api_key"));

        nasaWireMock.stubFor(get(urlPathEqualTo("/FLR")).willReturn(aResponse().withStatus(503)));
        nasaWireMock.stubFor(get(urlPathEqualTo("/CME")).willReturn(aResponse().withStatus(503)));
        nasaWireMock.stubFor(get(urlPathEqualTo("/GST")).willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> apiClient.get()
                .uri("/api/v1/space-weather?startDate=2026-12-01&endDate=2026-12-05")
                .retrieve()
                .toBodilessEntity())
                .isInstanceOf(HttpServerErrorException.ServiceUnavailable.class);
        nasaWireMock.verify(getRequestedFor(urlPathEqualTo("/FLR"))
                .withoutQueryParam("api_key"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void fetchesApodBasicListPromotesHdUrlAndPersistsApodSnapshot() {
        nasaWireMock.stubFor(get(urlPathEqualTo("/apod-basic"))
                .withQueryParam("page", equalTo("1"))
                .withQueryParam("per_page", equalTo("1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody("""
                                [
                                  {
                                    "date": "2026-12-21",
                                    "title": "NGC 1365",
                                    "explanation": "<strong>Explanation:</strong> Spiral galaxy.",
                                    "media_type": "image",
                                    "url": "https://science.nasa.gov/image-article/apod-2026-december-21-ngc-1365/",
                                    "hdurl": "https://assets.science.nasa.gov/NGC1365.jpg",
                                    "copyright": "<a href=\\"https://example.com\\">Test Author</a>"
                                  }
                                ]
                                """)));

        Map<String, Object> response = apiClient.get()
                .uri("/api/v1/apod")
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});

        assertThat(response).containsEntry("stale", false);
        assertThat(response).containsEntry("source", "APOD");
        List<Map<String, Object>> items = (List<Map<String, Object>>) response.get("data");
        assertThat(items).hasSize(1);
        assertThat(items.getFirst())
                .containsEntry("url", "https://assets.science.nasa.gov/NGC1365.jpg")
                .containsEntry("hdUrl", "https://assets.science.nasa.gov/NGC1365.jpg")
                .containsEntry("copyright", "Test Author")
                .containsEntry("serviceVersion", "wp-v2");
        assertThat(snapshotRepository.findAll())
                .anyMatch(s -> "APOD".equals(s.getSourceApi()));
        nasaWireMock.verify(getRequestedFor(urlPathEqualTo("/apod-basic"))
                .withoutQueryParam("api_key"));
    }

    @Test
    void registersLogsInAndEnforcesWatchlistOwnershipInPostgres() {
        ResponseEntity<AuthResponse> regResponse = apiClient.post()
                .uri("/api/v1/auth/register")
                .body(new RegisterRequest("alpha@orbitaldeck.space", "Password123!", "Alpha"))
                .retrieve()
                .toEntity(AuthResponse.class);
        assertThat(regResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        AuthResponse loginResponse = apiClient.post()
                .uri("/api/v1/auth/login")
                .body(new LoginRequest("alpha@orbitaldeck.space", "Password123!"))
                .retrieve()
                .body(AuthResponse.class);
        assertThat(loginResponse).isNotNull();
        String alphaToken = loginResponse.token();

        WatchlistAsteroidDto created = apiClient.post()
                .uri("/api/v1/watchlist/asteroids")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alphaToken)
                .body(new CreateWatchlistAsteroidRequest("3542519", "(2010 PK9)", new BigDecimal("4.5000"), true))
                .retrieve()
                .body(WatchlistAsteroidDto.class);
        assertThat(created).isNotNull();

        List<WatchlistAsteroidDto> listed = apiClient.get()
                .uri("/api/v1/watchlist/asteroids")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alphaToken)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        assertThat(listed).hasSize(1);

        AuthResponse betaReg = apiClient.post()
                .uri("/api/v1/auth/register")
                .body(new RegisterRequest("beta@orbitaldeck.space", "Password123!", "Beta"))
                .retrieve()
                .body(AuthResponse.class);
        String betaToken = Objects.requireNonNull(betaReg).token();

        assertThatThrownBy(() -> apiClient.delete()
                .uri("/api/v1/watchlist/asteroids/" + created.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + betaToken)
                .retrieve()
                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);

        ResponseEntity<Void> deleteResponse = apiClient.delete()
                .uri("/api/v1/watchlist/asteroids/" + created.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alphaToken)
                .retrieve()
                .toBodilessEntity();
        assertThat(deleteResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void enforcesAuthMePatchAlertEvaluationAndAuthRateLimitingEndToEnd() {
        // 1. GET /api/v1/auth/me requires JWT and returns 401 ProblemDetail when unauthenticated
        assertThatThrownBy(() -> apiClient.get()
                .uri("/api/v1/auth/me")
                .retrieve()
                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.Unauthorized.class)
                .satisfies(ex -> {
                    HttpClientErrorException unauthorized = (HttpClientErrorException) ex;
                    assertThat(unauthorized.getResponseHeaders().getContentType()).isNotNull();
                    assertThat(unauthorized.getResponseHeaders().getContentType().getCharset())
                            .isEqualTo(StandardCharsets.UTF_8);
                    ProblemDetail problem = unauthorized.getResponseBodyAs(ProblemDetail.class);
                    assertThat(problem).isNotNull();
                    assertThat(problem.getStatus()).isEqualTo(401);
                });

        AuthResponse alpha = Objects.requireNonNull(apiClient.post()
                .uri("/api/v1/auth/register")
                .header("X-Forwarded-For", "198.51.100.1")
                .body(new RegisterRequest("me-alpha@orbitaldeck.space", "Password123!", "Alpha Operator"))
                .retrieve()
                .body(AuthResponse.class));

        AuthResponse beta = Objects.requireNonNull(apiClient.post()
                .uri("/api/v1/auth/register")
                .header("X-Forwarded-For", "198.51.100.2")
                .body(new RegisterRequest("me-beta@orbitaldeck.space", "Password123!", "Beta Operator"))
                .retrieve()
                .body(AuthResponse.class));

        UserProfileDto profile = apiClient.get()
                .uri("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alpha.token())
                .retrieve()
                .body(UserProfileDto.class);
        assertThat(profile).isNotNull();
        assertThat(profile.userId()).isEqualTo(alpha.userId());
        assertThat(profile.email()).isEqualTo("me-alpha@orbitaldeck.space");
        assertThat(profile.displayName()).isEqualTo("Alpha Operator");
        assertThat(profile.createdAt()).isNotNull();

        // 2. PATCH /api/v1/watchlist/asteroids/{id} updates persisted fields, rejects empty body, blocks cross-user
        WatchlistAsteroidDto watchedNeo = Objects.requireNonNull(apiClient.post()
                .uri("/api/v1/watchlist/asteroids")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alpha.token())
                .body(new CreateWatchlistAsteroidRequest("3542519", "(2010 PK9)", new BigDecimal("2.0000"), false))
                .retrieve()
                .body(WatchlistAsteroidDto.class));

        WatchlistAsteroidDto patchedNeo = apiClient.patch()
                .uri("/api/v1/watchlist/asteroids/" + watchedNeo.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alpha.token())
                .body(new UpdateWatchlistAsteroidRequest(new BigDecimal("10.0000"), true))
                .retrieve()
                .body(WatchlistAsteroidDto.class);
        assertThat(patchedNeo).isNotNull();
        assertThat(patchedNeo.alertThresholdLunarDist()).isEqualByComparingTo("10.0000");
        assertThat(patchedNeo.notifyOnHazardous()).isTrue();

        assertThatThrownBy(() -> apiClient.patch()
                .uri("/api/v1/watchlist/asteroids/" + watchedNeo.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alpha.token())
                .body(new UpdateWatchlistAsteroidRequest(null, null))
                .retrieve()
                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.BadRequest.class);

        assertThatThrownBy(() -> apiClient.patch()
                .uri("/api/v1/watchlist/asteroids/" + watchedNeo.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + beta.token())
                .body(new UpdateWatchlistAsteroidRequest(new BigDecimal("1.5000"), null))
                .retrieve()
                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);

        // 3. Zero-quota alert evaluation against persisted NEOWS + EONET snapshots with idempotent dedupe
        WatchedEventDto watchedEvent = Objects.requireNonNull(apiClient.post()
                .uri("/api/v1/watchlist/events")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alpha.token())
                .body(new CreateWatchedEventRequest("EONET_2736", "Iceberg B22A", "seaLakeIce", "open"))
                .retrieve()
                .body(WatchedEventDto.class));
        assertThat(watchedEvent.lastSeenStatus()).isEqualTo("open");

        snapshotRepository.save(new TelemetrySnapshot(
                "NEOWS",
                LocalDate.of(2026, 12, 21),
                Map.of("near_earth_objects", Map.of(
                        "2026-12-22", List.of(Map.of(
                                "neo_reference_id", "3542519",
                                "name", "(2010 PK9)",
                                "is_potentially_hazardous_asteroid", true,
                                "close_approach_data", List.of(Map.of(
                                        "close_approach_date", "2026-12-22",
                                        "orbiting_body", "Earth",
                                        "miss_distance", Map.of("lunar", "4.25")
                                ))
                        ))
                ))
        ));
        snapshotRepository.save(new TelemetrySnapshot(
                "EONET",
                LocalDate.of(2026, 12, 21),
                Map.of(
                        "type", "FeatureCollection",
                        "features", List.of(Map.of(
                                "type", "Feature",
                                "properties", Map.of(
                                        "id", "EONET_2736",
                                        "title", "Iceberg B22A",
                                        "closed", "2026-12-21T12:00:00Z"
                                )
                        ))
                )
        ));

        int firstRun = watchlistAlertEvaluator.evaluateLatestSnapshots();
        int secondRun = watchlistAlertEvaluator.evaluateLatestSnapshots();
        assertThat(firstRun).isEqualTo(3);
        assertThat(secondRun).isZero();

        WatchlistAlertInboxDto inbox = Objects.requireNonNull(apiClient.get()
                .uri("/api/v1/watchlist/alerts")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alpha.token())
                .retrieve()
                .body(WatchlistAlertInboxDto.class));
        assertThat(inbox.alerts()).hasSize(3);
        assertThat(inbox.unacknowledgedCount()).isEqualTo(3L);

        WatchlistAlertDto firstAlert = inbox.alerts().getFirst();
        assertThatThrownBy(() -> apiClient.patch()
                .uri("/api/v1/watchlist/alerts/" + firstAlert.id() + "/acknowledge")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + beta.token())
                .retrieve()
                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);

        WatchlistAlertDto acked = Objects.requireNonNull(apiClient.patch()
                .uri("/api/v1/watchlist/alerts/" + firstAlert.id() + "/acknowledge")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alpha.token())
                .retrieve()
                .body(WatchlistAlertDto.class));
        assertThat(acked.acknowledged()).isTrue();

        AcknowledgeAllAlertsResponse ackAll = Objects.requireNonNull(apiClient.post()
                .uri("/api/v1/watchlist/alerts/acknowledge-all")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alpha.token())
                .retrieve()
                .body(AcknowledgeAllAlertsResponse.class));
        assertThat(ackAll.updatedCount()).isEqualTo(2);

        WatchlistAlertInboxDto unackedAfter = Objects.requireNonNull(apiClient.get()
                .uri("/api/v1/watchlist/alerts?unacknowledgedOnly=true")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alpha.token())
                .retrieve()
                .body(WatchlistAlertInboxDto.class));
        assertThat(unackedAfter.alerts()).isEmpty();
        assertThat(unackedAfter.unacknowledgedCount()).isZero();

        assertThatThrownBy(() -> apiClient.delete()
                .uri("/api/v1/watchlist/alerts/" + firstAlert.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + beta.token())
                .retrieve()
                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);

        ResponseEntity<Void> deletedAlert = apiClient.delete()
                .uri("/api/v1/watchlist/alerts/" + firstAlert.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alpha.token())
                .retrieve()
                .toBodilessEntity();
        assertThat(deletedAlert.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // 4. Per-IP auth rate limiting triggers 429 ProblemDetail + Retry-After on the 11th request
        String throttledIp = "203.0.113.77";
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> apiClient.post()
                    .uri("/api/v1/auth/login")
                    .header("X-Forwarded-For", throttledIp)
                    .body(new LoginRequest("me-alpha@orbitaldeck.space", "WrongPassword!"))
                    .retrieve()
                    .toBodilessEntity())
                    .isInstanceOf(HttpClientErrorException.Unauthorized.class);
        }
        assertThatThrownBy(() -> apiClient.post()
                .uri("/api/v1/auth/login")
                .header("X-Forwarded-For", throttledIp)
                .body(new LoginRequest("me-alpha@orbitaldeck.space", "WrongPassword!"))
                .retrieve()
                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.TooManyRequests.class)
                .satisfies(ex -> {
                    HttpClientErrorException tooMany = (HttpClientErrorException) ex;
                    assertThat(tooMany.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isNotBlank();
                    ProblemDetail problem = tooMany.getResponseBodyAs(ProblemDetail.class);
                    assertThat(problem).isNotNull();
                    assertThat(problem.getStatus()).isEqualTo(429);
                });
    }
}
