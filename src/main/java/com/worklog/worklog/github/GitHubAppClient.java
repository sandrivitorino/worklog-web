package com.worklog.worklog.github;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cliente da API do GitHub como GitHub App. O app assina um JWT de 10 minutos com a chave privada e troca por
 * um token da instalação, que vale cerca de 1 hora. Um token novo é pedido a cada uso; nenhum é guardado.
 * Tokens e a chave nunca vão para logs.
 */
@Component
public class GitHubAppClient {

    private static final Logger log = LoggerFactory.getLogger(GitHubAppClient.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int PAGE_SIZE = 100;

    private final RestClient rest;
    private final String appId;
    private final String slug;
    private final String privateKeyPem;
    private final Clock clock;

    private volatile PrivateKey privateKey; // lida no primeiro uso: o app sobe mesmo sem chave
    private volatile Long botUserId;        // id do usuário "<slug>[bot]", buscado uma vez

    public GitHubAppClient(RestClient.Builder builder,
                           @Value("${github.app.id}") String appId,
                           @Value("${github.app.slug}") String slug,
                           @Value("${github.app.private-key}") String privateKeyPem,
                           Clock clock) {
        this.rest = builder
                .baseUrl("https://api.github.com")
                .defaultHeader("Accept", "application/vnd.github+json")
                .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
                .build();
        this.appId = appId;
        this.slug = slug;
        this.privateKeyPem = privateKeyPem;
        this.clock = clock;
    }

    /** @throws InstallationRevokedException se o GitHub responder 401 ou 404 */
    public String installationToken(long installationId) {
        try {
            TokenResponse body = rest.post()
                    .uri("/app/installations/{id}/access_tokens", installationId)
                    .header("Authorization", "Bearer " + appJwt())
                    .retrieve()
                    .body(TokenResponse.class);
            if (body == null || body.token() == null) {
                throw new GitHubException("O GitHub não devolveu o acesso ao repositório. Tente novamente mais tarde.");
            }
            return body.token();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().isSameCodeAs(HttpStatus.UNAUTHORIZED) || e.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                log.warn("GitHub recusou o token da instalação {}: {}", installationId, e.getStatusCode());
                throw new InstallationRevokedException(
                        "O Worklog perdeu o acesso ao seu repositório. Instale o app de novo e escolha o repositório.", e);
            }
            throw failure("pedir o token da instalação " + installationId, e);
        } catch (RestClientException e) {
            throw failure("pedir o token da instalação " + installationId, e);
        }
    }

    /** JWT RS256: iss = id do app, iat = agora - 60 s (tolerância de relógio), exp = iat + 10 min. */
    String appJwt() {
        long now = clock.instant().getEpochSecond();
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iat", now - 60);
        claims.put("exp", now + 540);
        claims.put("iss", appId);

        String header = base64Url(JSON.writeValueAsBytes(Map.of("alg", "RS256", "typ", "JWT")));
        String payload = base64Url(JSON.writeValueAsBytes(claims));
        String signingInput = header + "." + payload;
        try {
            Signature signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(privateKey());
            signer.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            return signingInput + "." + base64Url(signer.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Não foi possível assinar o JWT do GitHub App.", e);
        }
    }

    private PrivateKey privateKey() {
        PrivateKey key = privateKey;
        if (key == null) {
            key = parsePrivateKey(privateKeyPem);
            privateKey = key;
        }
        return key;
    }

    /** PEM em PKCS#8. Um "\n" escrito, comum em variáveis de ambiente, vira quebra de linha. */
    static PrivateKey parsePrivateKey(String pem) {
        String text = pem == null ? "" : pem.replace("\\n", "\n");
        if (text.contains("BEGIN RSA PRIVATE KEY")) {
            throw new IllegalStateException("A chave do GitHub App está em PKCS#1. Converta para PKCS#8 com: "
                    + "openssl pkcs8 -topk8 -nocrypt -in chave-do-github.pem -out chave-pkcs8.pem");
        }
        String base64 = text.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        try {
            byte[] der = Base64.getDecoder().decode(base64);
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            throw new IllegalStateException("A chave privada do GitHub App (GITHUB_APP_PRIVATE_KEY) é inválida. "
                    + "Ela precisa estar em PKCS#8 (openssl pkcs8 -topk8 -nocrypt).");
        }
    }

    /** Repositórios ("dono/nome") que a instalação enxerga. */
    public List<String> listInstallationRepos(long installationId) {
        String token = installationToken(installationId);
        List<String> repos = new ArrayList<>();
        try {
            for (int page = 1; ; page++) {
                ReposPage body = rest.get()
                        .uri("/installation/repositories?per_page={pp}&page={p}", PAGE_SIZE, page)
                        .header("Authorization", "Bearer " + token)
                        .retrieve()
                        .body(ReposPage.class);
                List<Repo> items = body == null || body.repositories() == null ? List.of() : body.repositories();
                items.forEach(r -> repos.add(r.fullName()));
                if (items.size() < PAGE_SIZE) {
                    return repos;
                }
            }
        } catch (RestClientException e) {
            throw failure("listar os repositórios da instalação " + installationId, e);
        }
    }

    /** Instalações que o token da pessoa enxerga (GET /user/installations), incluindo as de organizações. */
    public List<UserInstallation> listUserInstallations(String userAccessToken) {
        List<UserInstallation> found = new ArrayList<>();
        try {
            for (int page = 1; ; page++) {
                InstallationsPage body = rest.get()
                        .uri("/user/installations?per_page={pp}&page={p}", PAGE_SIZE, page)
                        .header("Authorization", "Bearer " + userAccessToken)
                        .retrieve()
                        .body(InstallationsPage.class);
                List<Installation> items = body == null || body.installations() == null ? List.of() : body.installations();
                items.stream()
                        .filter(i -> i.account() != null && i.account().id() != null)
                        .forEach(i -> found.add(new UserInstallation(i.id(), i.account().id())));
                if (items.size() < PAGE_SIZE) {
                    return found;
                }
            }
        } catch (RestClientException e) {
            throw failure("listar as instalações da pessoa", e);
        }
    }

    /** Cria ou substitui o arquivo inteiro. Em conflito de sha (409), busca o sha atual e tenta mais uma vez. */
    public PublishResult upsertFile(long installationId, String repoFullName, PublicationDoc doc, CommitAuthor author) {
        String[] repo = splitRepo(repoFullName);
        String token = installationToken(installationId);
        String message = doc.commitMessage() + "\n\n" + coAuthorLine();

        String sha = currentSha(token, repo, doc.path());
        try {
            return put(token, repo, doc, author, message, sha);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                throw repoGone(repoFullName, e);
            }
            if (!e.getStatusCode().isSameCodeAs(HttpStatus.CONFLICT)) {
                throw failure("publicar " + doc.path() + " em " + repoFullName, e);
            }
            log.info("Conflito ao publicar {} em {}; tentando de novo com o sha atual", doc.path(), repoFullName);
        } catch (RestClientException e) {
            throw failure("publicar " + doc.path() + " em " + repoFullName, e);
        }

        String freshSha = currentSha(token, repo, doc.path());
        try {
            return put(token, repo, doc, author, message, freshSha);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                throw repoGone(repoFullName, e);
            }
            throw failure("publicar " + doc.path() + " em " + repoFullName + " (segunda tentativa)", e);
        } catch (RestClientException e) {
            throw failure("publicar " + doc.path() + " em " + repoFullName + " (segunda tentativa)", e);
        }
    }

    private PublishResult put(String token, String[] repo, PublicationDoc doc, CommitAuthor author, String message, String sha) {
        // Serializado pelo Jackson: o texto nunca é concatenado no JSON.
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", message);
        body.put("content", Base64.getEncoder().encodeToString(doc.content().getBytes(StandardCharsets.UTF_8)));
        body.put("author", Map.of("name", author.name(), "email", author.email()));
        if (sha != null) {
            body.put("sha", sha);
        }
        PutResponse response = withPath(rest.put(), repo, doc.path())
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(PutResponse.class);
        if (response == null || response.commit() == null) {
            throw new GitHubException("O GitHub não confirmou a publicação. Confira o repositório e tente de novo.");
        }
        return new PublishResult(response.commit().sha());
    }

    /** sha atual do arquivo, ou null se ele não existe. Outros erros interrompem a publicação. */
    private String currentSha(String token, String[] repo, String path) {
        try {
            FileResponse file = withPath(rest.get(), repo, path)
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(FileResponse.class);
            return file == null ? null : file.sha();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                return null;
            }
            throw failure("ler " + path, e);
        } catch (RestClientException e) {
            throw failure("ler " + path, e);
        }
    }

    /** Cada pedaço do caminho vira uma variável da URL, para ser codificado (uma "/" na variável viraria %2F). */
    private static <S extends RestClient.RequestHeadersSpec<S>> S withPath(
            RestClient.RequestHeadersUriSpec<S> spec, String[] repo, String path) {
        String[] segments = path.split("/");
        StringBuilder template = new StringBuilder("/repos/{owner}/{repo}/contents");
        Object[] vars = new Object[segments.length + 2];
        vars[0] = repo[0];
        vars[1] = repo[1];
        for (int i = 0; i < segments.length; i++) {
            template.append("/{s").append(i).append('}');
            vars[i + 2] = segments[i];
        }
        return spec.uri(template.toString(), vars);
    }

    private static String[] splitRepo(String repoFullName) {
        String[] parts = repoFullName == null ? new String[0] : repoFullName.split("/", -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new IllegalArgumentException("Repositório inválido: esperado \"dono/nome\".");
        }
        return parts;
    }

    /** Linha que mostra que o commit veio do app. O e-mail do bot leva o id do usuário "<slug>[bot]". */
    private String coAuthorLine() {
        String botLogin = slug + "[bot]";
        Long id = botUserId();
        String email = (id == null ? "" : id + "+") + botLogin + "@users.noreply.github.com";
        return "Co-authored-by: " + botLogin + " <" + email + ">";
    }

    private Long botUserId() {
        Long id = botUserId;
        if (id != null) {
            return id;
        }
        try {
            GitHubUser user = rest.get().uri("/users/{login}", slug + "[bot]").retrieve().body(GitHubUser.class);
            if (user != null && user.id() != null) {
                botUserId = user.id();
                return user.id();
            }
        } catch (RestClientException e) {
            log.warn("Não foi possível buscar o id do bot {}[bot]; usando e-mail sem id", slug);
        }
        return null;
    }

    private static RepoUnavailableException repoGone(String repoFullName, RestClientException e) {
        log.warn("GitHub respondeu 404 ao gravar em {}: repositório indisponível", repoFullName);
        return new RepoUnavailableException(repoFullName, e);
    }

    private static GitHubException failure(String action, RestClientException e) {
        // Só o status vai para o log: corpo e cabeçalhos podem ter dados sensíveis.
        String status = e instanceof RestClientResponseException r ? r.getStatusCode().toString() : e.getClass().getSimpleName();
        log.warn("GitHub falhou ao {}: {}", action, status);
        return new GitHubException("Não consegui publicar no GitHub agora. Tente novamente mais tarde.", e);
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TokenResponse(String token) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReposPage(List<Repo> repositories) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Repo(@JsonProperty("full_name") String fullName) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record InstallationsPage(List<Installation> installations) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Installation(long id, Account account) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Account(Long id) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record FileResponse(String sha) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PutResponse(Commit commit) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Commit(String sha) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GitHubUser(Long id) {
    }
}
