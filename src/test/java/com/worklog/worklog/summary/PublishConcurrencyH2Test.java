package com.worklog.worklog.summary;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Clique duplo no H2 (modo PostgreSQL), que também trava a linha com SELECT ... FOR UPDATE. */
@SpringBootTest
@ActiveProfiles("test")
class PublishConcurrencyH2Test extends PublishConcurrencyContract {
}
