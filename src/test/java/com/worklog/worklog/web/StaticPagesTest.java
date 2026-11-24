package com.worklog.worklog.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StaticPagesTest {

    @Autowired
    MockMvc mvc;

    @Test
    void login_page_is_public_pt_br_and_starts_github_login() throws Exception {
        mvc.perform(get("/login.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<html lang=\"pt-BR\">")))
                .andExpect(content().string(containsString("/oauth2/authorization/github")))
                .andExpect(content().string(containsString("/privacidade.html")));
    }

    @Test
    void privacy_page_is_public_pt_br_and_mentions_gemini() throws Exception {
        mvc.perform(get("/privacidade.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<html lang=\"pt-BR\">")))
                .andExpect(content().string(containsString("Gemini")));
    }

    /** Revisao final: a pagina nao pode prometer menos uso da IA do que o envio automatico faz. */
    @Test
    void privacy_page_says_auto_publish_uses_the_ai_when_there_is_no_summary() throws Exception {
        // a pagina declara <meta charset="utf-8">; o MockMvc, sem charset no Content-Type, leria em ISO-8859-1
        String html = mvc.perform(get("/privacidade.html")).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        org.assertj.core.api.Assertions.assertThat(html).contains("Com a publicação automática ligada");
    }

    @Test
    void app_anonymous_redirects_to_login() throws Exception {
        mvc.perform(get("/")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login.html"));
    }

    @Test
    void app_authenticated_returns_the_page() throws Exception {
        // "/" encaminha (forward) para index.html; o MockMvc registra o forward sem executa-lo
        mvc.perform(get("/").with(oauth2Login()))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("index.html"));
        mvc.perform(get("/index.html").with(oauth2Login()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<html lang=\"pt-BR\">")))
                .andExpect(content().string(containsString("/js/app.js")));
    }

    @Test
    void index_html_anonymous_also_redirects_to_login() throws Exception {
        mvc.perform(get("/index.html")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login.html"));
    }

    @Test
    void static_assets_are_public() throws Exception {
        mvc.perform(get("/css/app.css")).andExpect(status().isOk());
        mvc.perform(get("/js/api.js")).andExpect(status().isOk());
        mvc.perform(get("/js/app.js")).andExpect(status().isOk());
    }
}
