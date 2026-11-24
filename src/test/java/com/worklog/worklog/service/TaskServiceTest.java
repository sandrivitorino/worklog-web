package com.worklog.worklog.service;

import com.worklog.worklog.ai.GeminiService;
import com.worklog.worklog.entity.Task;
import com.worklog.worklog.repository.TaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TaskServiceTest {

    // 24/11/2026 22:30 em Sao Paulo (ja e dia 25 em UTC)
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-25T01:30:00Z"), ZoneId.of("America/Sao_Paulo"));

    private TaskRepository repository;
    private GeminiService gemini;
    private TaskService service;

    @BeforeEach
    void setUp() {
        repository = mock(TaskRepository.class);
        gemini = mock(GeminiService.class);
        service = new TaskService(repository, gemini, clock);
    }

    @Test
    void hojeUsaOFusoConfiguradoENaoODoServidor() {
        service.listarTasksDeHoje();

        verify(repository).findByDataGreaterThanEqualAndDataLessThanOrderByDataAscIdAsc(
                LocalDateTime.of(2026, 11, 24, 0, 0),
                LocalDateTime.of(2026, 11, 25, 0, 0));
    }

    @Test
    void semTasksHojeNaoChamaAIA() {
        when(repository.findByDataGreaterThanEqualAndDataLessThanOrderByDataAscIdAsc(any(), any()))
                .thenReturn(List.of());

        assertThat(service.gerarResumoHojeComIA()).isEmpty();
        verifyNoInteractions(gemini);
    }

    @Test
    void enviaAsDescricoesParaAIA() {
        when(repository.findByDataGreaterThanEqualAndDataLessThanOrderByDataAscIdAsc(any(), any()))
                .thenReturn(List.of(new Task("a", LocalDateTime.now(clock)), new Task("b", LocalDateTime.now(clock))));
        when(gemini.gerarResumo(List.of("a", "b"))).thenReturn("resumo");

        assertThat(service.gerarResumoHojeComIA()).contains("resumo");
    }

    @Test
    void editarTaskInexistenteDevolveFalse() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThat(service.editarTask(99L, "x")).isFalse();
    }

    @Test
    void deletarTaskInexistenteNaoApagaNada() {
        when(repository.existsById(99L)).thenReturn(false);

        assertThat(service.deletarTask(99L)).isFalse();
        verify(repository, never()).deleteById(any());
    }
}
