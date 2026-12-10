package com.worklog.worklog.job;

import com.worklog.worklog.ai.AiSummary;
import com.worklog.worklog.github.PublishResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Duas execuções do agendador ao mesmo tempo publicam uma vez só. Roda no H2 e no Postgres. */
abstract class JobConcurrencyContract extends JobTestSupport {

    @Autowired
    PublishJobService job;

    @Test
    void two_concurrent_runs_publish_once() throws Exception {
        person(1, "America/Sao_Paulo", LocalTime.of(23, 0));
        when(gemini.generateSummary(anyList())).thenReturn(new AiSummary("Resumo.", List.of()));
        when(github.upsertFile(anyLong(), anyString(), any(), any())).thenAnswer(inv -> {
            Thread.sleep(300);
            return new PublishResult("c1");
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<JobResult>> runs = List.of(
                    pool.submit(() -> { start.await(); return job.runDue(); }),
                    pool.submit(() -> { start.await(); return job.runDue(); }));
            start.countDown();
            JobResult a = runs.get(0).get(30, TimeUnit.SECONDS);
            JobResult b = runs.get(1).get(30, TimeUnit.SECONDS);

            verify(github, times(1)).upsertFile(anyLong(), anyString(), any(), any());
            assertThat(a.published() + b.published()).isEqualTo(1);
            assertThat(a.failed() + b.failed()).isZero();
        } finally {
            pool.shutdownNow();
        }
    }
}
