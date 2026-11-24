package com.worklog.worklog.github;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GitHubServiceTest {

    private static final String URL = "https://api.github.com/repos/dona/logs/contents/logs/2026-11-24.md";

    // 24/11/2026 22:30 em Sao Paulo = 25/11 01:30 em UTC: o arquivo tem que ser o do dia 24.
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-25T01:30:00Z"), ZoneId.of("America/Sao_Paulo"));

    private MockRestServiceServer server;
    private GitHubService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        service = new GitHubService(builder, "token-teste", "dona", "logs", clock);
    }

    @Test
    void criaOArquivoQuandoEleNaoExiste() {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer token-teste"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.PUT))
                .andExpect(jsonPath("$.sha").doesNotExist())
                .andExpect(jsonPath("$.message").value("docs: adiciona resumo do dia 24/11/2026"))
                .andRespond(withStatus(HttpStatus.CREATED));

        service.publicarResumoDoDia("Resumo ção");
        server.verify();
    }

    @Test
    void acrescentaAoArquivoExistenteComOSha() {
        String atual = Base64.getMimeEncoder().encodeToString("## conteúdo antigo".getBytes(StandardCharsets.UTF_8));
        String esperado = Base64.getEncoder().encodeToString(
                "## conteúdo antigo\n\n---\n\n### Atualização - 22:30\n\nnovo\n".getBytes(StandardCharsets.UTF_8));

        server.expect(requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"sha\":\"abc\",\"content\":\"" + atual.replace("\r\n", "\\n") + "\"}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.PUT))
                .andExpect(jsonPath("$.sha").value("abc"))
                .andExpect(jsonPath("$.content").value(esperado))
                .andExpect(jsonPath("$.message").value(containsString("atualiza")))
                .andRespond(withSuccess());

        service.publicarResumoDoDia("novo");
        server.verify();
    }

    @Test
    void tokenInvalidoNaoTentaCriarOArquivo() {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        server.expect(never(), requestTo(URL));

        assertThatThrownBy(() -> service.publicarResumoDoDia("x"))
                .isInstanceOf(GitHubException.class);
        server.verify();
    }
}
