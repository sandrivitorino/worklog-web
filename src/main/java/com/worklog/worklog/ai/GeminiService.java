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
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
public class GeminiService {

    private static final Logger log = LoggerFactory.getLogger(GeminiService.class);

    static final int MAX_THEMES = 5;

    private static final String PROMPT =
            "Resuma as atividades abaixo em um único parágrafo curto, profissional e direto, em português, "
                    + "no campo \"resumo\". Não dê múltiplas opções e não use títulos. "
                    + "No campo \"temas\", liste de 1 a 5 temas técnicos curtos, em minúsculas, "
                    + "com hífen no lugar de espaços (ex.: \"oauth\", \"github-apps\").\n\n";

    /** Pede a resposta em JSON neste formato: {"resumo": "...", "temas": [...]}. */
    private static final Map<String, Object> GENERATION_CONFIG = Map.of(
            "responseMimeType", "application/json",
            "responseSchema", Map.of(
                    "type", "OBJECT",
                    "properties", Map.of(
                            "resumo", Map.of("type", "STRING"),
                            "temas", Map.of("type", "ARRAY", "items", Map.of("type", "STRING"))),
                    "required", List.of("resumo", "temas")));

    private static final JsonMapper JSON = JsonMapper.builder().build();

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

    /** @throws AiSummaryException se a API falhar ou não devolver o JSON esperado */
    public AiSummary generateSummary(List<String> entries) {
        StringBuilder prompt = new StringBuilder(PROMPT);
        entries.forEach(e -> prompt.append("- ").append(e).append("\n"));

        // Serializado pelo Jackson: o texto da pessoa nunca é concatenado no JSON.
        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt.toString())))),
                "generationConfig", GENERATION_CONFIG);

        GeminiResponse response;
        try {
            response = restClient.post()
                    .uri("/models/{model}:generateContent", model)
                    // Chave no cabeçalho, não na URL, para não aparecer em logs.
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(GeminiResponse.class);
        } catch (RestClientResponseException e) {
            log.warn("Gemini respondeu {}", e.getStatusCode());
            if (e.getStatusCode().isSameCodeAs(HttpStatus.TOO_MANY_REQUESTS)) {
                throw new AiSummaryException("Limite de uso da IA atingido. Tente novamente em alguns minutos.", e);
            }
            throw new AiSummaryException("A IA não conseguiu gerar o resumo agora. Tente novamente mais tarde.", e);
        } catch (RestClientException e) {
            log.warn("Falha ao chamar o Gemini: {}", e.getMessage());
            throw new AiSummaryException("Não foi possível falar com a IA. Tente novamente mais tarde.", e);
        }

        return parse(extractText(response));
    }

    private static AiSummary parse(String json) {
        SummaryJson parsed;
        try {
            parsed = JSON.readValue(json, SummaryJson.class);
        } catch (JacksonException e) {
            log.warn("Gemini devolveu um texto que não é o JSON esperado");
            throw new AiSummaryException("A IA devolveu uma resposta num formato inesperado.", e);
        }
        if (parsed == null || parsed.resumo() == null || parsed.resumo().isBlank()) {
            throw new AiSummaryException("A IA devolveu um resumo vazio.");
        }
        List<String> themes = parsed.temas() == null ? List.of() : parsed.temas().stream()
                .filter(Objects::nonNull)
                .map(t -> t.strip().toLowerCase(Locale.ROOT))
                .filter(t -> !t.isEmpty())
                .limit(MAX_THEMES)
                .toList();
        return new AiSummary(parsed.resumo().strip(), themes);
    }

    private static String extractText(GeminiResponse response) {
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

    /** Campos em português porque são os nomes pedidos ao modelo no esquema. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record SummaryJson(String resumo, List<String> temas) {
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
