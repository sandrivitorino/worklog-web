package com.worklog.worklog.controller;

import com.worklog.worklog.model.TelegramUpdate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

@RestController
public class TelegramController {

    @PostMapping("/webhook")
    public void receberMensagem(@RequestBody TelegramUpdate update) {

        String mensagem = update.getMessage().getText();
        Long chatId = update.getMessage().getChat().getId();

        System.out.println("Mensagem: " + mensagem);

        if (mensagem.startsWith("/task")) {

            String conteudo = mensagem.replace("/task", "").trim();

            System.out.println("Task recebida: " + conteudo);

            enviarMensagem(chatId, "Task salva: " + conteudo);

        } else {
            enviarMensagem(chatId, "Comando não reconhecido");
        }
    }

    private final String token = "TOKEN_REMOVIDO";

    public void enviarMensagem(Long chatId, String texto) {

        String url = "https://api.telegram.org/bot" + token + "/sendMessage";

        RestTemplate restTemplate = new RestTemplate();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        String json = "{ \"chat_id\": " + chatId + ", \"text\": \"" + texto + "\" }";

        HttpEntity<String> entity = new HttpEntity<>(json, headers);

        restTemplate.postForObject(url, entity, String.class);
    }


}
