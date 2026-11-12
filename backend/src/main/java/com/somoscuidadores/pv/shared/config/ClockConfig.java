package com.somoscuidadores.pv.shared.config;

import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    /** Reloj único de la aplicación, inyectable y sustituible en tests. */
    @Bean
    public Clock clock() {
        return Clock.system(BusinessTime.ZONE);
    }
}
