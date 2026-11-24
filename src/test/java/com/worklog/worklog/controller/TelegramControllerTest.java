package com.worklog.worklog.controller;

import com.worklog.worklog.telegram.TelegramCommandService;
import com.worklog.worklog.telegram.TelegramUpdate;
import com.worklog.worklog.telegram.TelegramUpdate.Chat;
import com.worklog.worklog.telegram.TelegramUpdate.Message;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class TelegramControllerTest {

    private final TelegramCommandService commands = mock(TelegramCommandService.class);

    private static TelegramUpdate update(Long chatId, String text) {
        return new TelegramUpdate(1L, new Message(text, new Chat(chatId), 0L));
    }

    @Test
    void segredoErradoEhRecusado() {
        var controller = new TelegramController(commands, "segredo", "");

        var resposta = controller.receberMensagem("outro", update(1L, "/today"));

        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        verifyNoInteractions(commands);
    }

    @Test
    void segredoCertoProcessa() {
        var controller = new TelegramController(commands, "segredo", "");

        var resposta = controller.receberMensagem("segredo", update(1L, "/today"));

        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(commands).processarAsync(1L, "/today");
    }

    @Test
    void mensagemSemTextoEhIgnoradaSemErro() {
        var controller = new TelegramController(commands, "", "");

        var resposta = controller.receberMensagem(null, update(1L, null));

        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifyNoInteractions(commands);
    }

    @Test
    void updateSemMessageEhIgnorado() {
        var controller = new TelegramController(commands, "", "");

        var resposta = controller.receberMensagem(null, new TelegramUpdate(1L, null));

        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifyNoInteractions(commands);
    }

    @Test
    void chatNaoAutorizadoEhIgnorado() {
        var controller = new TelegramController(commands, "", "10, 20");

        controller.receberMensagem(null, update(99L, "/today"));
        controller.receberMensagem(null, update(20L, "/today"));

        verify(commands, never()).processarAsync(eq(99L), any());
        verify(commands).processarAsync(20L, "/today");
    }
}
