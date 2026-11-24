package com.worklog.worklog.security;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Regras de acesso. Usa o segredo do agendador do perfil de teste ("segredo-falso"). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityConfigTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    OAuth2AuthorizedClientRepository authorizedClients;

    @Test
    void api_anonymous_gets_401_json() throws Exception {
        mvc.perform(get("/api/entries/today"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void page_anonymous_redirects_to_login() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login.html"));
    }

    @Test
    void login_and_privacy_pages_are_public() throws Exception {
        mvc.perform(get("/login.html")).andExpect(status().is(org.hamcrest.Matchers.not(401)))
                .andExpect(status().is(org.hamcrest.Matchers.not(302)));
        mvc.perform(get("/privacidade.html")).andExpect(status().is(org.hamcrest.Matchers.not(401)))
                .andExpect(status().is(org.hamcrest.Matchers.not(302)));
    }

    @Test
    void github_login_starts_at_oauth2_authorization() throws Exception {
        mvc.perform(get("/oauth2/authorization/github"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("https://github.com/login/oauth/authorize?")));
    }

    @Test
    void job_without_secret_is_401() throws Exception {
        mvc.perform(post("/internal/jobs/run")).andExpect(status().isUnauthorized());
    }

    @Test
    void job_with_wrong_secret_is_401() throws Exception {
        mvc.perform(post("/internal/jobs/run").header("X-Job-Secret", "segredo-errado")).andExpect(status().isUnauthorized());
    }

    @Test
    void job_with_correct_secret_passes_security_without_csrf() throws Exception {
        mvc.perform(post("/internal/jobs/run").header("X-Job-Secret", "segredo-falso"))
                .andExpect(status().is(org.hamcrest.Matchers.not(401)))
                .andExpect(status().is(org.hamcrest.Matchers.not(403)));
    }

    @Test
    void logged_in_user_cannot_use_job_endpoint_without_secret() throws Exception {
        mvc.perform(post("/internal/jobs/run").with(oauth2Login()).with(csrf())).andExpect(status().isUnauthorized());
    }

    @Test
    void state_changing_api_call_without_csrf_is_403() throws Exception {
        mvc.perform(post("/api/entries").with(oauth2Login()).contentType("application/json").content("{\"text\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    /** Como o navegador faz: le o cookie XSRF-TOKEN de uma resposta e devolve o valor no cabecalho X-XSRF-TOKEN. */
    @Test
    void state_changing_api_call_with_csrf_cookie_value_in_header_passes_security() throws Exception {
        var login = oauth2Login();
        Cookie xsrf = mvc.perform(get("/login.html").with(login))
                .andReturn().getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrf).as("cookie XSRF-TOKEN enviado ao navegador").isNotNull();
        assertThat(xsrf.isHttpOnly()).as("o JavaScript precisa ler o cookie").isFalse();

        mvc.perform(post("/api/entries").with(login).cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType("application/json").content("{\"text\":\"x\"}"))
                .andExpect(status().is(org.hamcrest.Matchers.not(401)))
                .andExpect(status().is(org.hamcrest.Matchers.not(403)));
    }

    @Test
    void user_oauth_token_is_kept_only_in_the_http_session() {
        assertThat(authorizedClients).isInstanceOf(HttpSessionOAuth2AuthorizedClientRepository.class);
    }
}
