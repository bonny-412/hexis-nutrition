package com.hexisnutrition.backend.googlecalendar;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Sostituisce il client Google vero con quello in memoria. */
@TestConfiguration
public class GoogleCalendarFakeConfig {

    @Bean
    @Primary
    public FakeGoogleCalendarClient fakeGoogleCalendarClient() {
        return new FakeGoogleCalendarClient();
    }
}
