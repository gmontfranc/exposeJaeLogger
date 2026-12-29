package dev.exposejae.deathtracker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication
@EnableCaching
@ConfigurationPropertiesScan
public class DeathTrackerApplication {

    public static void main(String[] args) {
        SpringApplication.run(DeathTrackerApplication.class, args);
    }
}
