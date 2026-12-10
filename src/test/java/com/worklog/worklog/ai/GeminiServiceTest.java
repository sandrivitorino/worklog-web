package com.worklog.worklog.ai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GeminiServiceTest {

    private static final String URL =
            "https://generativelanguage.googleapis.com/v1beta/models/modelo-teste:generateContent";

    private MockRestServiceServer server;
    private GeminiService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        service = new GeminiService(builder, "chave-teste", "modelo-teste");
    }

    /** Monta a resposta do Gemini cujo primeiro "part" tem o texto dado (serializado, não concatenado). */
    private static String respostaComTexto(String texto) {
        return JsonMapper.builder().build().writeValueAsString(Map.of(
                "candidates", List.of(Map.of("content", Map.of("parts", List.of(Map.of("text", texto)))))));
    }

    private void responde(String textoDoModelo) {
        server.expect(requestTo(URL)).andRespond(withSuccess(respostaComTexto(textoDoModelo), MediaType.APPLICATION_JSON));
    }

    @Test
    void devolveResumoETemasDoJsonEstruturado() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "chave-teste"))
                .andExpect(jsonPath("$.contents[0].parts[0].text").value(containsString("- estudei JPA")))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andExpect(jsonPath("$.generationConfig.responseSchema.properties.resumo.type").value("STRING"))
                .andExpect(jsonPath("$.generationConfig.responseSchema.properties.temas.type").value("ARRAY"))
                .andExpect(jsonPath("$.generationConfig.responseSchema.required").value(hasItems("resumo", "temas")))
                .andRespond(withSuccess(respostaComTexto("{\"resumo\":\"Hoje estudei JPA.\",\"temas\":[\"jpa\"]}"),
                        MediaType.APPLICATION_JSON));

        assertThat(service.generateSummary(List.of("estudei JPA"))).isEqualTo(new AiSummary("Hoje estudei JPA.", List.of("jpa")));
        server.verify();
    }

    @Test
    void chaveNuncaVaiNaUrl() {
        server.expect(requestTo(org.hamcrest.Matchers.not(containsString("chave-teste"))))
                .andRespond(withSuccess(respostaComTexto("{\"resumo\":\"R.\",\"temas\":[]}"), MediaType.APPLICATION_JSON));

        service.generateSummary(List.of("x"));
        server.verify();
    }

    @Test
    void resumoEhAparadoETemasSaoNormalizados() {
        responde("{\"resumo\":\"  Hoje estudei JPA.  \",\"temas\":[\" JPA \",\"Spring\",\"\",\"  \",\"a\",\"b\",\"c\",\"d\"]}");

        AiSummary s = service.generateSummary(List.of("x"));

        assertThat(s.summary()).isEqualTo("Hoje estudei JPA.");
        assertThat(s.themes()).containsExactly("jpa", "spring", "a", "b", "c");
    }

    @Test
    void temasAusentesViramListaVazia() {
        responde("{\"resumo\":\"Hoje estudei JPA.\"}");

        assertThat(service.generateSummary(List.of("x")).themes()).isEmpty();
    }

    @Test
    void temasNulosViramListaVazia() {
        responde("{\"resumo\":\"Hoje estudei JPA.\",\"temas\":null}");

        assertThat(service.generateSummary(List.of("x")).themes()).isEmpty();
    }

    // A IA devolve lixo -> erro claro (o chamador oferece a lista simples).

    @Test
    void textoQueNaoEhJsonEhErro() {
        responde("Claro! Aqui esta o seu resumo: hoje voce estudou JPA.");

        assertThatThrownBy(() -> service.generateSummary(List.of("x"))).isInstanceOf(AiSummaryException.class);
    }

    @Test
    void resumoEmBrancoEhErro() {
        responde("{\"resumo\":\"   \",\"temas\":[\"jpa\"]}");

        assertThatThrownBy(() -> service.generateSummary(List.of("x"))).isInstanceOf(AiSummaryException.class);
    }

    @Test
    void resumoAusenteEhErro() {
        responde("{\"temas\":[\"jpa\"]}");

        assertThatThrownBy(() -> service.generateSummary(List.of("x"))).isInstanceOf(AiSummaryException.class);
    }

    @Test
    void limiteAtingidoViraMensagemAmigavel() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> service.generateSummary(List.of("x")))
                .isInstanceOf(AiSummaryException.class)
                .hasMessageContaining("Limite");
    }

    @Test
    void respostaSemCandidatosEhErro() {
        server.expect(requestTo(URL)).andRespond(withSuccess("{\"candidates\":[]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> service.generateSummary(List.of("x"))).isInstanceOf(AiSummaryException.class);
    }
}
