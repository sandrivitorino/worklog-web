package com.worklog.worklog.telegram;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;

@Component
public class TelegramClient {

    private static final Logger log = LoggerFactory.getLogger(TelegramClient.class);

    private final RestClient restClient;

    public TelegramClient(RestClient.Builder builder,
                          @Value("${telegram.bot.token}") String token) {
        this.restClient = builder
                .baseUrl("https://api.telegram.org/bot" + token)
                .build();
    }

    public void enviarMensagem(Long chatId, String texto) {
        try {
            // O corpo vai como Map e o Jackson gera o JSON: aspas e quebras de linha no texto nao quebram mais a requisicao.
            restClient.post()
                    .uri("/sendMessage")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("chat_id", chatId, "text", texto))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.error("Falha ao enviar mensagem para o Telegram: {}", e.getMessage());
        }
    }
}
