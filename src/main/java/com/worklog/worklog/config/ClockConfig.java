package com.worklog.worklog.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Relogio da aplicacao em UTC. O fuso de cada pessoa entra so no UserClock.
 * Ter o Clock como bean permite usar um relogio fixo nos testes.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
