package com.worklog.worklog;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;

@SpringBootApplication(exclude = {DataSourceAutoConfiguration.class})
public class WorklogApplication {

	public static void main(String[] args) {
        SpringApplication.run(WorklogApplication.class, args);
	}

}
