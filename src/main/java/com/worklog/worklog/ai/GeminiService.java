package com.worklog.worklog.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

@Service
public class GeminiService {

    private static final Logger log = LoggerFactory.getLogger(GeminiService.class);

    private static final String PROMPT =
            "Resuma as atividades abaixo em um unico paragrafo curto, profissional e direto, em portugues. "
                    + "Nao de multiplas opcoes e nao use titulos.\n\n";

    private final RestClient restClient;
    private final String apiKey;
    private final String model;

    public GeminiService(RestClient.Builder builder,
                         @Value("${gemini.api.key}") String apiKey,
                         @Value("${gemini.model:gemini-flash-latest}") String model) {
        this.restClient = builder
                .baseUrl("https://generativelanguage.googleapis.com/v1beta")
                .build();
        this.apiKey = apiKey;
        this.model = model;
    }

    /**
     * Gera um resumo das tarefas informadas.
     *
     * @throws AiSummaryException se a API falhar ou devolver uma resposta sem texto
     */
    public String gerarResumo(List<String> tarefas) {
        StringBuilder texto = new StringBuilder(PROMPT);
        tarefas.forEach(t -> texto.append("- ").append(t).append("\n"));

        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", texto.toString())))));

        GeminiResponse response;
        try {
            response = restClient.post()
                    .uri("/models/{model}:generateContent", model)
                    // A chave vai no cabecalho, e nao na URL, para nao aparecer em logs de requisicao.
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(GeminiResponse.class);
        } catch (RestClientResponseException e) {
            log.warn("Gemini respondeu {}: {}", e.getStatusCode(), e.getResponseBodyAsString());
            if (e.getStatusCode().isSameCodeAs(HttpStatus.TOO_MANY_REQUESTS)) {
                throw new AiSummaryException("Limite de uso da IA atingido. Tente novamente em alguns minutos.", e);
            }
            throw new AiSummaryException("A IA nao conseguiu gerar o resumo agora. Tente novamente mais tarde.", e);
        } catch (RestClientException e) {
            log.warn("Falha ao chamar o Gemini: {}", e.getMessage());
            throw new AiSummaryException("Nao foi possivel falar com a IA. Tente novamente mais tarde.", e);
        }

        return extrairTexto(response);
    }

    private String extrairTexto(GeminiResponse response) {
        if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
            throw new AiSummaryException("A IA devolveu uma resposta vazia.");
        }
        Content content = response.candidates().get(0).content();
        if (content == null || content.parts() == null || content.parts().isEmpty()) {
            throw new AiSummaryException("A IA devolveu uma resposta vazia.");
        }
        String text = content.parts().get(0).text();
        if (text == null || text.isBlank()) {
            throw new AiSummaryException("A IA devolveu uma resposta vazia.");
        }
        return text.trim();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GeminiResponse(List<Candidate> candidates) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Candidate(Content content) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Content(List<Part> parts) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Part(String text) {
    }
}
