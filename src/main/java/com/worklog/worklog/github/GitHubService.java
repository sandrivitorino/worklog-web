package com.worklog.worklog.github;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/** Publica o resumo do dia em logs/AAAA-MM-DD.md no repositorio configurado. */
@Service
public class GitHubService {

    private static final Logger log = LoggerFactory.getLogger(GitHubService.class);
    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final RestClient restClient;
    private final String owner;
    private final String repo;
    private final Clock clock;

    public GitHubService(RestClient.Builder builder,
                         @Value("${github.token}") String token,
                         @Value("${github.owner}") String owner,
                         @Value("${github.repo}") String repo,
                         Clock clock) {
        this.restClient = builder
                .baseUrl("https://api.github.com")
                .defaultHeader("Authorization", "Bearer " + token)
                .defaultHeader("Accept", "application/vnd.github+json")
                .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
                .build();
        this.owner = owner;
        this.repo = repo;
        this.clock = clock;
    }

    /**
     * Cria o arquivo do dia ou acrescenta uma nova secao a ele.
     *
     * @throws GitHubException se a API do GitHub recusar ou falhar
     */
    public void publicarResumoDoDia(String resumo) {
        LocalDate hoje = LocalDate.now(clock);
        // O nome vai como variavel separada: uma "/" dentro de variavel seria codificada como %2F.
        String arquivo = hoje + ".md";

        try {
            ArquivoExistente existente = buscarArquivo(arquivo);

            String conteudo;
            String mensagemCommit;
            if (existente == null) {
                conteudo = "## 📅 " + hoje.format(DATA_BR) + "\n\n"
                        + "### Versão inicial\n\n"
                        + resumo + "\n";
                mensagemCommit = "docs: adiciona resumo do dia " + hoje.format(DATA_BR);
            } else {
                conteudo = existente.conteudo().stripTrailing() + "\n\n---\n\n"
                        + "### Atualização - " + LocalTime.now(clock).format(HORA) + "\n\n"
                        + resumo + "\n";
                mensagemCommit = "docs: atualiza resumo do dia " + hoje.format(DATA_BR);
            }

            Map<String, Object> request = new HashMap<>();
            request.put("message", mensagemCommit);
            request.put("content", Base64.getEncoder().encodeToString(conteudo.getBytes(StandardCharsets.UTF_8)));
            if (existente != null) {
                request.put("sha", existente.sha());
            }

            restClient.put()
                    .uri("/repos/{owner}/{repo}/contents/logs/{file}", owner, repo, arquivo)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();

        } catch (RestClientException e) {
            log.error("Falha ao publicar no GitHub: {}", e.getMessage());
            throw new GitHubException("Não consegui enviar para o GitHub. Confira o token e o repositório.", e);
        }
    }

    /** Devolve o arquivo atual, ou null se ele ainda nao existe (404). Outros erros sobem como excecao. */
    private ArquivoExistente buscarArquivo(String arquivo) {
        try {
            ContentsResponse body = restClient.get()
                    .uri("/repos/{owner}/{repo}/contents/logs/{file}", owner, repo, arquivo)
                    .retrieve()
                    .body(ContentsResponse.class);
            if (body == null) {
                return null;
            }
            // O GitHub devolve o base64 quebrado em linhas; o decoder MIME aceita isso.
            String texto = new String(Base64.getMimeDecoder().decode(body.content()), StandardCharsets.UTF_8);
            return new ArquivoExistente(body.sha(), texto);
        } catch (HttpClientErrorException.NotFound e) {
            return null;
        }
    }

    private record ArquivoExistente(String sha, String conteudo) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ContentsResponse(String sha, String content) {
    }
}
