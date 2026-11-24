package com.worklog.worklog;

import com.worklog.worklog.entity.Task;
import com.worklog.worklog.repository.TaskRepository;
import com.worklog.worklog.service.TaskService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** Sobe a aplicacao inteira com banco em memoria e testa as consultas de verdade. */
@SpringBootTest
@ActiveProfiles("test")
class WorklogApplicationTests {

	@Autowired
	private TaskService taskService;

	@Autowired
	private TaskRepository taskRepository;

	@Test
	void salvaListaEditaEApagaTasks() {
		Task a = taskService.salvarTask("primeira");
		Task b = taskService.salvarTask("x".repeat(Task.TAMANHO_MAXIMO));

		assertThat(taskService.listarTasksDeHoje()).extracting(Task::getId).containsExactly(a.getId(), b.getId());

		assertThat(taskService.editarTask(a.getId(), "editada")).isTrue();
		assertThat(taskRepository.findById(a.getId())).get().extracting(Task::getDescricao).isEqualTo("editada");

		assertThat(taskService.deletarTask(b.getId())).isTrue();
		assertThat(taskService.listarTasks()).extracting(Task::getId).containsExactly(a.getId());
	}
}
