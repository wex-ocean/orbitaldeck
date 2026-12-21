package com.orbitaldeck.client;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.orbitaldeck.config.AppProperties;
import com.orbitaldeck.exception.UpstreamRateLimitException;
import com.orbitaldeck.exception.UpstreamServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NasaWireMockAclTest {

    @RegisterExtension
    static final WireMockExtension nasaServer = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @RegisterExtension
    static final WireMockExtension eonetServer = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private NasaNeoClient nasaNeoClient;
    private NasaApodClient nasaApodClient;
    private NasaDonkiClient nasaDonkiClient;
    private EonetClient eonetClient;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties(
                new AppProperties.Nasa("TEST_NASA_KEY"),
                new AppProperties.Jwt("secret", 3600_000L),
                new AppProperties.Mars("fallback"),
                new AppProperties.Cors(List.of("http://localhost:4200"))
        );

        RestClient nasaRestClient = RestClient.builder()
                .baseUrl(nasaServer.baseUrl())
                .requestInterceptor(new NasaApiClientInterceptor(properties))
                .build();
        HttpServiceProxyFactory nasaFactory = HttpServiceProxyFactory
                .builderFor(RestClientAdapter.create(nasaRestClient))
                .build();
        nasaNeoClient = nasaFactory.createClient(NasaNeoClient.class);

        RestClient donkiRestClient = RestClient.builder()
                .baseUrl(nasaServer.baseUrl())
                .requestInterceptor(new PublicUpstreamErrorInterceptor("DONKI"))
                .build();
        nasaDonkiClient = HttpServiceProxyFactory
                .builderFor(RestClientAdapter.create(donkiRestClient))
                .build()
                .createClient(NasaDonkiClient.class);

        RestClient apodRestClient = RestClient.builder()
                .baseUrl(nasaServer.baseUrl())
                .requestInterceptor(new PublicUpstreamErrorInterceptor("APOD"))
                .build();
        nasaApodClient = HttpServiceProxyFactory
                .builderFor(RestClientAdapter.create(apodRestClient))
                .build()
                .createClient(NasaApodClient.class);

        RestClient eonetRestClient = RestClient.builder()
                .baseUrl(eonetServer.baseUrl())
                .requestInterceptor(new EonetErrorInterceptor())
                .build();
        HttpServiceProxyFactory eonetFactory = HttpServiceProxyFactory
                .builderFor(RestClientAdapter.create(eonetRestClient))
                .build();
        eonetClient = eonetFactory.createClient(EonetClient.class);
    }

    @Test
    void appendsApiKeyToNasaNeoFeedAndLeavesEonetUnauthenticated() {
        nasaServer.stubFor(get(urlPathEqualTo("/neo/rest/v1/feed"))
                .withQueryParam("api_key", equalTo("TEST_NASA_KEY"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                        .withBody("""
                                {
                                  "near_earth_objects": {
                                    "2026-12-01": [
                                      {
                                        "neo_reference_id": "3542519",
                                        "name": "(2010 PK9)",
                                        "is_potentially_hazardous_asteroid": true
                                      }
                                    ]
                                  }
                                }
                                """)));

        eonetServer.stubFor(get(urlPathEqualTo("/api/v3/events/geojson"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                        .withBody("""
                                {
                                  "type": "FeatureCollection",
                                  "features": []
                                }
                                """)));

        Map<String, Object> feed = nasaNeoClient.getFeed("2026-12-01", "2026-12-02");
        Map<String, Object> geoJson = eonetClient.getEventsGeoJson("wildfires", "open", 7, null);

        assertThat(feed).containsKey("near_earth_objects");
        assertThat(geoJson).containsEntry("type", "FeatureCollection");

        nasaServer.verify(getRequestedFor(urlPathEqualTo("/neo/rest/v1/feed"))
                .withQueryParam("api_key", equalTo("TEST_NASA_KEY")));
        eonetServer.verify(getRequestedFor(urlPathEqualTo("/api/v3/events/geojson"))
                .withoutQueryParam("api_key"));
    }

    @Test
    void translatesWireMock429And503ResponsesWithoutApiKeyOnPublicUpstreams() {
        nasaServer.stubFor(get(urlPathEqualTo("/apod-basic/261201"))
                .willReturn(aResponse()
                        .withStatus(429)
                        .withHeader(HttpHeaders.RETRY_AFTER, "45")));

        nasaServer.stubFor(get(urlPathEqualTo("/FLR"))
                .willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> nasaApodClient.getApodByCode("261201"))
                .isInstanceOf(UpstreamRateLimitException.class)
                .satisfies(ex -> assertThat(((UpstreamRateLimitException) ex).getRetryAfterSeconds())
                        .isEqualTo(45L));

        assertThatThrownBy(() -> nasaDonkiClient.getSolarFlares("2026-12-01", "2026-12-05"))
                .isInstanceOf(UpstreamServiceException.class)
                .satisfies(ex -> assertThat(((UpstreamServiceException) ex).getUpstreamStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));

        nasaServer.verify(getRequestedFor(urlPathEqualTo("/apod-basic/261201"))
                .withoutQueryParam("api_key"));
        nasaServer.verify(getRequestedFor(urlPathEqualTo("/FLR"))
                .withoutQueryParam("api_key"));
    }

    @Test
    void normalizesEonetRssXmlContentTypeToJson() {
        eonetServer.stubFor(get(urlPathEqualTo("/api/v3/events/geojson"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader(HttpHeaders.CONTENT_TYPE, "application/rss+xml; charset=utf-8")
                        .withBody("""
                                {
                                  "type": "FeatureCollection",
                                  "features": [
                                    {
                                      "type": "Feature",
                                      "geometry": { "type": "Point", "coordinates": [-120.5, 38.7] },
                                      "properties": { "id": "EONET_1", "title": "Test Fire" }
                                    }
                                  ]
                                }
                                """)));

        Map<String, Object> geoJson = eonetClient.getEventsGeoJson(null, "open", 7, null);

        assertThat(geoJson).containsEntry("type", "FeatureCollection");
        assertThat(geoJson).containsKey("features");
    }
}
