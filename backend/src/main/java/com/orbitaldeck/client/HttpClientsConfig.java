package com.orbitaldeck.client;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.support.RestClientHttpServiceGroupConfigurer;
import org.springframework.web.service.registry.ImportHttpServices;

@Configuration
@ImportHttpServices(
        group = "nasa",
        types = {
                NasaNeoClient.class,
                NasaEpicClient.class
        }
)
@ImportHttpServices(
        group = "donki",
        types = {
                NasaDonkiClient.class
        }
)
@ImportHttpServices(
        group = "apod",
        types = {
                NasaApodClient.class
        }
)
@ImportHttpServices(
        group = "eonet",
        types = {
                EonetClient.class
        }
)
public class HttpClientsConfig {

    @Bean
    public RestClientHttpServiceGroupConfigurer nasaHttpServiceGroupConfigurer(
            NasaApiClientInterceptor nasaApiClientInterceptor
    ) {
        return groups -> groups.filterByName("nasa")
                .forEachClient((group, builder) -> builder.requestInterceptor(nasaApiClientInterceptor));
    }

    @Bean
    public RestClientHttpServiceGroupConfigurer donkiHttpServiceGroupConfigurer() {
        PublicUpstreamErrorInterceptor interceptor = new PublicUpstreamErrorInterceptor("DONKI");
        return groups -> groups.filterByName("donki")
                .forEachClient((group, builder) -> builder.requestInterceptor(interceptor));
    }

    @Bean
    public RestClientHttpServiceGroupConfigurer apodHttpServiceGroupConfigurer() {
        PublicUpstreamErrorInterceptor interceptor = new PublicUpstreamErrorInterceptor("APOD");
        return groups -> groups.filterByName("apod")
                .forEachClient((group, builder) -> builder.requestInterceptor(interceptor));
    }

    @Bean
    public RestClientHttpServiceGroupConfigurer eonetHttpServiceGroupConfigurer(
            EonetErrorInterceptor eonetErrorInterceptor
    ) {
        return groups -> groups.filterByName("eonet")
                .forEachClient((group, builder) -> builder.requestInterceptor(eonetErrorInterceptor));
    }
}
