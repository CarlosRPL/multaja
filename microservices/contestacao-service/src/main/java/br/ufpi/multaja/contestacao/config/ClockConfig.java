package br.ufpi.multaja.contestacao.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    public static final ZoneId ZONE = ZoneId.of("America/Fortaleza");

    @Bean
    Clock clock() {
        return Clock.system(ZONE);
    }
}
