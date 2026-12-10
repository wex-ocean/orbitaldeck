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
                NasaDonkiClient.class,
                NasaApodClient.class,
                NasaEpicClient.class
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
    public RestClientHttpServiceGroupConfigurer eonetHttpServiceGroupConfigurer(
            EonetErrorInterceptor eonetErrorInterceptor
    ) {
        return groups -> groups.filterByName("eonet")
                .forEachClient((group, builder) -> builder.requestInterceptor(eonetErrorInterceptor));
    }
}
