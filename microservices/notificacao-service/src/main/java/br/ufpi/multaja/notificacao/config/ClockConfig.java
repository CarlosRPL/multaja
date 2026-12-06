package br.ufpi.multaja.notificacao.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.boot.autoconfigure.validation.ValidationConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    public static final ZoneId ZONE = ZoneId.of("America/Fortaleza");

    @Bean
    Clock clock() {
        return Clock.system(ZONE);
    }

    /** Without this hook @PastOrPresent silently uses the JVM clock and ignores the Clock bean. */
    @Bean
    ValidationConfigurationCustomizer validationClockCustomizer(Clock clock) {
        return configuration -> configuration.clockProvider(() -> clock);
    }
}
