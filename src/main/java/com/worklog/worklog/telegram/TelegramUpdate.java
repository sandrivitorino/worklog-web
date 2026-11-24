package com.worklog.worklog.telegram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Parte do "Update" do Telegram que o bot usa.
 * Campos desconhecidos (fotos, stickers, mensagens editadas...) sao ignorados.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TelegramUpdate(
        @JsonProperty("update_id") Long updateId,
        Message message) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Message(String text, Chat chat, Long date) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Chat(Long id) {
    }

    /** Verdadeiro so para mensagens de texto com chat identificado. */
    public boolean hasText() {
        return message != null
                && message.text() != null
                && message.chat() != null
                && message.chat().id() != null;
    }
}
