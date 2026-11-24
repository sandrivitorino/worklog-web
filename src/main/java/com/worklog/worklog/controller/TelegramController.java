package com.worklog.worklog.controller;

import com.worklog.worklog.telegram.TelegramCommandService;
import com.worklog.worklog.telegram.TelegramUpdate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
public class TelegramController {

    private static final Logger log = LoggerFactory.getLogger(TelegramController.class);

    private final TelegramCommandService commandService;
    private final String webhookSecret;
    private final Set<Long> allowedChatIds;

    public TelegramController(TelegramCommandService commandService,
                              @Value("${telegram.webhook.secret:}") String webhookSecret,
                              @Value("${telegram.allowed-chat-ids:}") String allowedChatIds) {
        this.commandService = commandService;
        this.webhookSecret = webhookSecret;
        this.allowedChatIds = Arrays.stream(allowedChatIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::valueOf)
                .collect(Collectors.toUnmodifiableSet());

        if (webhookSecret.isBlank()) {
            log.warn("TELEGRAM_WEBHOOK_SECRET vazio: qualquer pessoa que souber a URL pode chamar /webhook.");
        }
        if (this.allowedChatIds.isEmpty()) {
            log.warn("TELEGRAM_ALLOWED_CHAT_IDS vazio: qualquer pessoa que achar o bot pode usá-lo.");
        }
    }

    @PostMapping("/webhook")
    public ResponseEntity<Void> receberMensagem(
            @RequestHeader(value = "X-Telegram-Bot-Api-Secret-Token", required = false) String secretHeader,
            @RequestBody TelegramUpdate update) {

        if (!webhookSecret.isBlank() && !segredoConfere(secretHeader)) {
            log.warn("Chamada ao webhook com segredo inválido recusada.");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        // Fotos, stickers, mensagens editadas etc. chegam sem texto: so confirmamos o recebimento.
        if (!update.hasText()) {
            return ResponseEntity.ok().build();
        }

        Long chatId = update.message().chat().id();
        if (!allowedChatIds.isEmpty() && !allowedChatIds.contains(chatId)) {
            log.warn("Mensagem ignorada do chat não autorizado {}", chatId);
            return ResponseEntity.ok().build();
        }

        // Responde 200 na hora; o processamento (IA, GitHub) continua em segundo plano.
        commandService.processarAsync(chatId, update.message().text());
        return ResponseEntity.ok().build();
    }

    private boolean segredoConfere(String recebido) {
        if (recebido == null) {
            return false;
        }
        // Comparacao em tempo constante, para nao vazar o segredo pelo tempo de resposta.
        return MessageDigest.isEqual(
                webhookSecret.getBytes(StandardCharsets.UTF_8),
                recebido.getBytes(StandardCharsets.UTF_8));
    }
}
