package com.worklog.worklog.telegram;

import com.worklog.worklog.ai.AiSummaryException;
import com.worklog.worklog.github.GitHubService;
import com.worklog.worklog.service.TaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class TelegramCommandServiceTest {

    private static final Long CHAT = 42L;

    private TaskService taskService;
    private GitHubService gitHub;
    private TelegramClient telegram;
    private TelegramCommandService service;

    @BeforeEach
    void setUp() {
        taskService = mock(TaskService.class);
        gitHub = mock(GitHubService.class);
        telegram = mock(TelegramClient.class);
        service = new TelegramCommandService(taskService, gitHub, telegram);
    }

    @Test
    void commitSemTasksNaoPublicaNada() {
        when(taskService.gerarResumoHojeComIA()).thenReturn(Optional.empty());

        service.processar(CHAT, "/commit");

        verifyNoInteractions(gitHub);
        verify(telegram).enviarMensagem(eq(CHAT), contains("nada para enviar"));
    }

    @Test
    void commitComErroDaIANaoPublicaAMensagemDeErro() {
        when(taskService.gerarResumoHojeComIA()).thenThrow(new AiSummaryException("Limite de uso da IA atingido."));

        service.processar(CHAT, "/commit");

        verifyNoInteractions(gitHub);
        verify(telegram).enviarMensagem(CHAT, "Limite de uso da IA atingido.");
    }

    @Test
    void commitComResumoPublicaNoGitHub() {
        when(taskService.gerarResumoHojeComIA()).thenReturn(Optional.of("Hoje estudei."));

        service.processar(CHAT, "/commit");

        verify(gitHub).publicarResumoDoDia("Hoje estudei.");
        verify(telegram).enviarMensagem(eq(CHAT), contains("GitHub"));
    }

    @Test
    void deleteUsaOIdDaTask() {
        when(taskService.deletarTask(12L)).thenReturn(true);

        service.processar(CHAT, "/delete #12");

        verify(taskService).deletarTask(12L);
    }

    @Test
    void editSeparaIdETexto() {
        when(taskService.editarTask(7L, "corrigi \"bugs\"")).thenReturn(true);

        service.processar(CHAT, "/edit 7 corrigi \"bugs\"");

        verify(taskService).editarTask(7L, "corrigi \"bugs\"");
    }

    @Test
    void taskComMencaoAoBotFunciona() {
        when(taskService.salvarTask(any())).thenReturn(mock(com.worklog.worklog.entity.Task.class));

        service.processar(CHAT, "/task@WorklogBot estudei /task no Telegram");

        // So o comando do comeco e removido, o resto do texto fica intacto.
        verify(taskService).salvarTask("estudei /task no Telegram");
    }

    @Test
    void erroInesperadoAvisaOUsuario() {
        when(taskService.listarTasksDeHoje()).thenThrow(new IllegalStateException("banco fora"));

        service.processar(CHAT, "/today");

        verify(telegram).enviarMensagem(eq(CHAT), contains("deu errado"));
    }
}
