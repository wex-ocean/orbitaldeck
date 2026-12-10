package com.orbitaldeck;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class OrbitalDeckApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrbitalDeckApplication.class, args);
    }
}
