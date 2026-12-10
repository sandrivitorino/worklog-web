package com.worklog.worklog.job;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Chamado pelo agendador externo. O segredo do cabeçalho é conferido no JobSecretFilter. */
@RestController
public class JobController {

    private final PublishJobService job;

    public JobController(PublishJobService job) {
        this.job = job;
    }

    @PostMapping("/internal/jobs/run")
    public JobResult run() {
        return job.runDue();
    }
}
