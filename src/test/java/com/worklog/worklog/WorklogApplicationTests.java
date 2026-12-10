package com.worklog.worklog;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Sobe a aplicação inteira com o perfil de teste (H2 em modo PostgreSQL + Flyway). */
@SpringBootTest
@ActiveProfiles("test")
class WorklogApplicationTests {

	@Test
	void contextLoads() {
	}
}
