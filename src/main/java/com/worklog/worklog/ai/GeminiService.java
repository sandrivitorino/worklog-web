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

    static final int MAX_TEMAS = 5;

    private static final String PROMPT =
            "Resuma as atividades abaixo em um unico paragrafo curto, profissional e direto, em portugues, "
                    + "no campo \"resumo\". Nao de multiplas opcoes e nao use titulos. "
                    + "No campo \"temas\", liste de 1 a 5 temas tecnicos curtos, em minusculas, "
                    + "com hifen no lugar de espacos (ex.: \"oauth\", \"github-apps\").\n\n";

    /**
     * Pede ao Gemini uma resposta em JSON com este formato. O modelo passa a devolver
     * {"resumo": "...", "temas": [...]} em vez de texto livre.
     */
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

    /**
     * Gera o resumo e os temas a partir dos registros do dia.
     *
     * @throws AiSummaryException se a API falhar ou devolver algo que nao e o JSON esperado
     */
    public AiSummary gerarResumo(List<String> registros) {
        StringBuilder texto = new StringBuilder(PROMPT);
        registros.forEach(r -> texto.append("- ").append(r).append("\n"));

        // O corpo e montado como objeto e serializado pelo Jackson: o texto do usuario nunca e concatenado no JSON.
        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", texto.toString())))),
                "generationConfig", GENERATION_CONFIG);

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

        return interpretar(extrairTexto(response));
    }

    private static AiSummary interpretar(String json) {
        ResumoJson parsed;
        try {
            parsed = JSON.readValue(json, ResumoJson.class);
        } catch (JacksonException e) {
            log.warn("Gemini devolveu um texto que nao e o JSON esperado");
            throw new AiSummaryException("A IA devolveu uma resposta num formato inesperado.", e);
        }
        if (parsed == null || parsed.resumo() == null || parsed.resumo().isBlank()) {
            throw new AiSummaryException("A IA devolveu um resumo vazio.");
        }
        List<String> temas = parsed.temas() == null ? List.of() : parsed.temas().stream()
                .filter(Objects::nonNull)
                .map(t -> t.strip().toLowerCase(Locale.ROOT))
                .filter(t -> !t.isEmpty())
                .limit(MAX_TEMAS)
                .toList();
        return new AiSummary(parsed.resumo().strip(), temas);
    }

    private static String extrairTexto(GeminiResponse response) {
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
    record ResumoJson(String resumo, List<String> temas) {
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
