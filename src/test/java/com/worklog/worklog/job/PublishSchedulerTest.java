package com.worklog.worklog.job;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PublishSchedulerTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(PublishScheduler.class)
            .withBean(PublishJobService.class, () -> mock(PublishJobService.class));

    @Test
    void each_tick_runs_the_job() {
        PublishJobService job = mock(PublishJobService.class);

        new PublishScheduler(job).tick();

        verify(job).runDue();
    }

    @Test
    void is_on_by_default() {
        context.run(ctx -> assertThat(ctx).hasSingleBean(PublishScheduler.class));
    }

    @Test
    void can_be_turned_off() {
        context.withPropertyValues("worklog.scheduler.enabled=false")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(PublishScheduler.class));
    }

    @Test
    void a_failed_tick_does_not_throw() {
        PublishJobService job = mock(PublishJobService.class);
        when(job.runDue()).thenThrow(new IllegalStateException("banco fora do ar"));

        new PublishScheduler(job).tick();

        verify(job).runDue();
    }
}
