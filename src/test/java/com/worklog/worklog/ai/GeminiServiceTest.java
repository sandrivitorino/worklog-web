package com.worklog.worklog.ai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

    @Test
    void devolveOTextoDoPrimeiroCandidato() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "chave-teste"))
                .andExpect(jsonPath("$.contents[0].parts[0].text").value(org.hamcrest.Matchers.containsString("- estudei JPA")))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[{"text":"  Hoje estudei JPA.  "}]}}]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(service.gerarResumo(List.of("estudei JPA"))).isEqualTo("Hoje estudei JPA.");
        server.verify();
    }

    @Test
    void limiteAtingidoViraMensagemAmigavel() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> service.gerarResumo(List.of("x")))
                .isInstanceOf(AiSummaryException.class)
                .hasMessageContaining("Limite");
    }

    @Test
    void respostaSemCandidatosEhErro() {
        server.expect(requestTo(URL)).andRespond(withSuccess("{\"candidates\":[]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> service.gerarResumo(List.of("x")))
                .isInstanceOf(AiSummaryException.class);
    }
}
