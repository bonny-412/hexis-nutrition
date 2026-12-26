package com.hexisnutrition.backend;

import com.hexisnutrition.backend.agenda.AgendaTempo;
import org.springframework.boot.autoconfigure.validation.ValidationConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * "Oggi" di {@code @PastOrPresent} è quello italiano, come in agenda: con il server in UTC, tra mezzanotte e le due
 * una visita di oggi verrebbe rifiutata come futura.
 */
@Configuration
public class ValidazioneConfig {

    @Bean
    ValidationConfigurationCustomizer oggiItaliano() {
        return configurazione -> configurazione.clockProvider(() -> Clock.system(AgendaTempo.FUSO));
    }
}
