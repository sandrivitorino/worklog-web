package com.worklog.worklog.github;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GitHubAppClientTest {

    private static final String API = "https://api.github.com";
    private static final long INSTALLATION = 42L;
    private static final String TOKEN_URL = API + "/app/installations/42/access_tokens";
    private static final String BOT_URL = API + "/users/worklog-teste%5Bbot%5D";
    private static final String FILE_URL = API + "/repos/ana/meus-logs/contents/logs/2026/11/2026-11-24.md";
    private static final Instant AGORA = Instant.parse("2026-11-24T12:00:00Z");
    private static final PublicationDoc DOC = new PublicationDoc(
            "logs/2026/11/2026-11-24.md", "# Terça, 24 de novembro de 2026\n\nEstudei ção 🚀\n",
            "docs(worklog): resumo de 24/11/2026 (oauth)");
    private static final CommitAuthor AUTOR = new CommitAuthor("Ana", "10+ana@users.noreply.github.com");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static KeyPair keys;
    private static String pem;

    private MockRestServiceServer server;
    private GitHubAppClient client;

    @BeforeAll
    static void gerarChave() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        keys = gen.generateKeyPair();
        pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(keys.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
    }

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GitHubAppClient(builder, "1234", "worklog-teste", pem, Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    private void expectToken() {
        server.expect(requestTo(TOKEN_URL)).andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"token\":\"ghs_inst\",\"expires_at\":\"2026-11-24T13:00:00Z\"}", MediaType.APPLICATION_JSON));
    }

    private void expectBotLookup() {
        server.expect(requestTo(BOT_URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"id\":777,\"login\":\"worklog-teste[bot]\"}", MediaType.APPLICATION_JSON));
    }

    private void expectFileMissing() {
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.GET)).andRespond(withStatus(HttpStatus.NOT_FOUND));
    }

    private void expectFileWithSha(String sha) {
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"sha\":\"" + sha + "\",\"content\":\"\"}", MediaType.APPLICATION_JSON));
    }

    private static String commitResponse(String sha) {
        return "{\"commit\":{\"sha\":\"" + sha + "\"}}";
    }

    // --- token de instalacao ---

    @Test
    void installation_token_uses_a_signed_jwt_from_the_app() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", startsWith("Bearer ")))
                .andExpect(request -> {
                    String jwt = request.getHeaders().getFirst("Authorization").substring("Bearer ".length());
                    String[] parts = jwt.split("\\.");
                    assertThat(parts).hasSize(3);

                    JsonNode header = JSON.readTree(Base64.getUrlDecoder().decode(parts[0]));
                    assertThat(header.get("alg").asString()).isEqualTo("RS256");

                    JsonNode claims = JSON.readTree(Base64.getUrlDecoder().decode(parts[1]));
                    assertThat(claims.get("iss").asString()).isEqualTo("1234");
                    assertThat(claims.get("iat").asLong()).isEqualTo(AGORA.getEpochSecond() - 60);
                    assertThat(claims.get("exp").asLong() - claims.get("iat").asLong()).isLessThanOrEqualTo(600);
                    assertThat(claims.get("exp").asLong()).isGreaterThan(AGORA.getEpochSecond());

                    try {
                        Signature verifier = Signature.getInstance("SHA256withRSA");
                        verifier.initVerify(keys.getPublic());
                        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
                        assertThat(verifier.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
                    } catch (Exception e) {
                        throw new AssertionError(e);
                    }
                })
                .andRespond(withSuccess("{\"token\":\"ghs_inst\"}", MediaType.APPLICATION_JSON));

        assertThat(client.installationToken(INSTALLATION)).isEqualTo("ghs_inst");
        server.verify();
    }

    @Test
    void private_key_with_escaped_newlines_from_env_is_accepted() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer s = MockRestServiceServer.bindTo(builder).build();
        GitHubAppClient c = new GitHubAppClient(builder, "1234", "worklog-teste", pem.replace("\n", "\\n"),
                Clock.fixed(AGORA, ZoneOffset.UTC));
        s.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("{\"token\":\"ghs_inst\"}", MediaType.APPLICATION_JSON));

        assertThat(c.installationToken(INSTALLATION)).isEqualTo("ghs_inst");
    }

    @Test
    void pkcs1_key_gives_a_message_explaining_the_conversion() {
        GitHubAppClient c = new GitHubAppClient(RestClient.builder(), "1234", "worklog-teste",
                "-----BEGIN RSA PRIVATE KEY-----\nAAAA\n-----END RSA PRIVATE KEY-----", Clock.fixed(AGORA, ZoneOffset.UTC));

        assertThatThrownBy(() -> c.installationToken(INSTALLATION))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("openssl pkcs8");
    }

    // Review Focus 3: instalacao removida ou revogada.

    @Test
    void token_401_means_installation_revoked() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.installationToken(INSTALLATION)).isInstanceOf(InstallationRevokedException.class);
    }

    @Test
    void token_404_means_installation_revoked() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> client.installationToken(INSTALLATION)).isInstanceOf(InstallationRevokedException.class);
    }

    @Test
    void revoked_installation_on_upsert_stops_before_touching_the_repo() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(never(), requestTo(FILE_URL));

        assertThatThrownBy(() -> client.upsertFile(INSTALLATION, "ana/meus-logs", DOC, AUTOR))
                .isInstanceOf(InstallationRevokedException.class);
        server.verify();
    }

    // --- listas ---

    @Test
    void lists_repositories_of_the_installation() {
        expectToken();
        server.expect(requestTo(API + "/installation/repositories?per_page=100&page=1"))
                .andExpect(header("Authorization", "Bearer ghs_inst"))
                .andRespond(withSuccess("{\"total_count\":2,\"repositories\":[{\"full_name\":\"ana/meus-logs\"},{\"full_name\":\"ana/outro\"}]}",
                        MediaType.APPLICATION_JSON));

        assertThat(client.listInstallationRepos(INSTALLATION)).containsExactly("ana/meus-logs", "ana/outro");
    }

    @Test
    void lists_installations_visible_to_the_user_token_with_their_owner() {
        server.expect(requestTo(API + "/user/installations?per_page=100&page=1"))
                .andExpect(header("Authorization", "Bearer gho_user"))
                .andRespond(withSuccess("{\"total_count\":2,\"installations\":["
                        + "{\"id\":42,\"account\":{\"id\":10,\"login\":\"ana\",\"type\":\"User\"}},"
                        + "{\"id\":43,\"account\":{\"id\":900,\"login\":\"empresa\",\"type\":\"Organization\"}}]}",
                        MediaType.APPLICATION_JSON));

        assertThat(client.listUserInstallations("gho_user")).containsExactly(
                new UserInstallation(42L, 10L), new UserInstallation(43L, 900L));
    }

    // --- upsertFile ---

    @Test
    void creates_file_when_missing_with_author_coauthor_and_base64_content() {
        expectToken();
        expectBotLookup();
        expectFileMissing();
        String esperado = Base64.getEncoder().encodeToString(DOC.content().getBytes(StandardCharsets.UTF_8));
        server.expect(requestTo(FILE_URL))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header("Authorization", "Bearer ghs_inst"))
                .andExpect(jsonPath("$.sha").doesNotExist())
                .andExpect(jsonPath("$.content").value(esperado))
                .andExpect(jsonPath("$.author.name").value("Ana"))
                .andExpect(jsonPath("$.author.email").value("10+ana@users.noreply.github.com"))
                .andExpect(jsonPath("$.message").value("docs(worklog): resumo de 24/11/2026 (oauth)\n\n"
                        + "Co-authored-by: worklog-teste[bot] <777+worklog-teste[bot]@users.noreply.github.com>"))
                .andRespond(withStatus(HttpStatus.CREATED).body(commitResponse("c1")).contentType(MediaType.APPLICATION_JSON));

        assertThat(client.upsertFile(INSTALLATION, "ana/meus-logs", DOC, AUTOR)).isEqualTo(new PublishResult("c1"));
        server.verify();
    }

    @Test
    void bot_id_is_looked_up_only_once() {
        expectToken();
        expectBotLookup();
        expectFileMissing();
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.PUT))
                .andRespond(withSuccess(commitResponse("c1"), MediaType.APPLICATION_JSON));
        expectToken();
        expectFileWithSha("s1");
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.PUT))
                .andRespond(withSuccess(commitResponse("c2"), MediaType.APPLICATION_JSON));

        client.upsertFile(INSTALLATION, "ana/meus-logs", DOC, AUTOR);
        assertThat(client.upsertFile(INSTALLATION, "ana/meus-logs", DOC, AUTOR).commitSha()).isEqualTo("c2");
        server.verify();
    }

    @Test
    void bot_lookup_failure_does_not_block_publishing() {
        expectToken();
        server.expect(requestTo(BOT_URL)).andRespond(withServerError());
        expectFileMissing();
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.PUT))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.endsWith(
                        "Co-authored-by: worklog-teste[bot] <worklog-teste[bot]@users.noreply.github.com>")))
                .andRespond(withSuccess(commitResponse("c1"), MediaType.APPLICATION_JSON));

        assertThat(client.upsertFile(INSTALLATION, "ana/meus-logs", DOC, AUTOR).commitSha()).isEqualTo("c1");
    }

    @Test
    void updates_existing_file_with_current_sha() {
        expectToken();
        expectBotLookup();
        expectFileWithSha("sha-atual");
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.PUT))
                .andExpect(jsonPath("$.sha").value("sha-atual"))
                .andRespond(withSuccess(commitResponse("c2"), MediaType.APPLICATION_JSON));

        assertThat(client.upsertFile(INSTALLATION, "ana/meus-logs", DOC, AUTOR).commitSha()).isEqualTo("c2");
        server.verify();
    }

    // Review Focus 4: arquivo mudou no GitHub enquanto isso.

    @Test
    void conflict_refetches_sha_and_retries_once() {
        expectToken();
        expectBotLookup();
        expectFileWithSha("velho");
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.PUT)).andExpect(jsonPath("$.sha").value("velho"))
                .andRespond(withStatus(HttpStatus.CONFLICT));
        expectFileWithSha("novo");
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.PUT)).andExpect(jsonPath("$.sha").value("novo"))
                .andRespond(withSuccess(commitResponse("c3"), MediaType.APPLICATION_JSON));

        assertThat(client.upsertFile(INSTALLATION, "ana/meus-logs", DOC, AUTOR).commitSha()).isEqualTo("c3");
        server.verify();
    }

    @Test
    void second_conflict_gives_up_with_github_exception() {
        expectToken();
        expectBotLookup();
        expectFileWithSha("velho");
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.PUT)).andRespond(withStatus(HttpStatus.CONFLICT));
        expectFileWithSha("novo");
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.PUT)).andRespond(withStatus(HttpStatus.CONFLICT));

        assertThatThrownBy(() -> client.upsertFile(INSTALLATION, "ana/meus-logs", DOC, AUTOR))
                .isInstanceOf(GitHubException.class)
                .isNotInstanceOf(InstallationRevokedException.class);
        server.verify();
    }

    /** Revisao final: repositorio apagado, renomeado ou tirado da instalacao responde 404 no PUT. */
    @Test
    void put_404_means_the_repository_is_gone() {
        expectToken();
        expectBotLookup();
        expectFileMissing();
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.PUT)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> client.upsertFile(INSTALLATION, "ana/meus-logs", DOC, AUTOR))
                .isInstanceOf(RepoUnavailableException.class)
                .hasMessageContaining("ana/meus-logs");
        server.verify();
    }

    @Test
    void server_error_reading_file_does_not_try_to_create_it() {
        expectToken();
        expectBotLookup();
        server.expect(requestTo(FILE_URL)).andExpect(method(HttpMethod.GET)).andRespond(withServerError());

        assertThatThrownBy(() -> client.upsertFile(INSTALLATION, "ana/meus-logs", DOC, AUTOR))
                .isInstanceOf(GitHubException.class);
        server.verify(); // nenhum PUT esperado: verify falharia se houvesse um
    }

    @Test
    void invalid_repo_name_is_rejected_before_any_request() {
        assertThatThrownBy(() -> client.upsertFile(INSTALLATION, "sem-barra", DOC, AUTOR))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.upsertFile(INSTALLATION, "a/b/c", DOC, AUTOR))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void error_messages_never_contain_tokens() {
        expectToken();
        expectBotLookup();
        server.expect(requestTo(FILE_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> client.upsertFile(INSTALLATION, "ana/meus-logs", DOC, AUTOR))
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("ghs_inst"));
    }
}
