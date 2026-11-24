package com.worklog.worklog.job;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** No Postgres real, com FOR UPDATE SKIP LOCKED de verdade. Sem Docker, a classe e pulada; o CI tem Docker. */
@SpringBootTest
@ActiveProfiles("test")
@Import(JobTestSupport.FixedClock.class)
@Testcontainers(disabledWithoutDocker = true)
class JobConcurrencyTest extends JobConcurrencyContract {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
}
