package com.worklog.worklog.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * Relogio da aplicacao, sempre no fuso configurado (padrao: America/Sao_Paulo).
 * Assim "hoje" nao muda quando o servidor roda em UTC, e os testes podem usar um relogio fixo.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock(@Value("${worklog.zone:America/Sao_Paulo}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
