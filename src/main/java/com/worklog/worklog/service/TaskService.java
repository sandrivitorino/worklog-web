package com.worklog.worklog.service;

import com.worklog.worklog.ai.GeminiService;
import com.worklog.worklog.entity.Task;
import com.worklog.worklog.repository.TaskRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Regras de negocio das tasks. Nao sabe nada de Telegram: devolve dados,
 * e quem chama decide como mostrar. Assim a mesma classe serve para uma futura versao web.
 */
@Service
public class TaskService {

    private final TaskRepository taskRepository;
    private final GeminiService geminiService;
    private final Clock clock;

    public TaskService(TaskRepository taskRepository, GeminiService geminiService, Clock clock) {
        this.taskRepository = taskRepository;
        this.geminiService = geminiService;
        this.clock = clock;
    }

    public Task salvarTask(String descricao) {
        return taskRepository.save(new Task(descricao, LocalDateTime.now(clock)));
    }

    public List<Task> listarTasks() {
        return taskRepository.findAllByOrderByDataAscIdAsc();
    }

    public List<Task> listarTasksDeHoje() {
        LocalDate hoje = LocalDate.now(clock);
        return taskRepository.findByDataGreaterThanEqualAndDataLessThanOrderByDataAscIdAsc(
                hoje.atStartOfDay(), hoje.plusDays(1).atStartOfDay());
    }

    /**
     * Resumo das tasks de hoje feito pela IA.
     *
     * @return vazio se nao ha tasks hoje
     * @throws com.worklog.worklog.ai.AiSummaryException se a IA falhar
     */
    public Optional<String> gerarResumoHojeComIA() {
        List<Task> tasks = listarTasksDeHoje();
        if (tasks.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(geminiService.gerarResumo(tasks.stream().map(Task::getDescricao).toList()));
    }

    /** @return false se a task nao existe */
    @Transactional
    public boolean deletarTask(Long id) {
        if (!taskRepository.existsById(id)) {
            return false;
        }
        taskRepository.deleteById(id);
        return true;
    }

    /** @return false se a task nao existe */
    @Transactional
    public boolean editarTask(Long id, String novoTexto) {
        return taskRepository.findById(id)
                .map(task -> {
                    task.setDescricao(novoTexto);
                    return true;
                })
                .orElse(false);
    }
}
