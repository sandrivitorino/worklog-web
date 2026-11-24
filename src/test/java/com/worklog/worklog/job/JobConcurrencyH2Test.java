package com.worklog.worklog.job;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(JobTestSupport.FixedClock.class)
class JobConcurrencyH2Test extends JobConcurrencyContract {
}
