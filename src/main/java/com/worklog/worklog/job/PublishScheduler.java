package com.worklog.worklog.job;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Roda o envio automático de dentro do próprio app, enquanto ele estiver no ar.
 * A chamada externa (POST /internal/jobs/run) continua existindo para hospedagens que dormem sem tráfego.
 * As duas podem coincidir sem publicar duas vezes: o job trava cada pessoa antes de publicar.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "worklog.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class PublishScheduler {

    private static final Logger log = LoggerFactory.getLogger(PublishScheduler.class);

    private final PublishJobService job;

    public PublishScheduler(PublishJobService job) {
        this.job = job;
    }

    @Scheduled(fixedDelayString = "${worklog.scheduler.interval:PT5M}",
            initialDelayString = "${worklog.scheduler.initial-delay:PT1M}")
    public void tick() {
        try {
            job.runDue();
        } catch (RuntimeException e) {
            log.error("Envio automático interrompido: {}", e.getClass().getSimpleName(), e);
        }
    }
}
