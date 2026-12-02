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

    private String utf8(String url) throws Exception {
        // as paginas declaram <meta charset="utf-8">; sem charset no Content-Type o MockMvc leria em ISO-8859-1
        return mvc.perform(get(url)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * Tarefa 16: o titulo alterna entre duas frases, mas leitores de tela e buscadores leem um texto so.
     * A copia animada e decorativa (aria-hidden) e as duas frases ficam no mesmo lugar: sem pulo de layout.
     */
    @Test
    void login_headline_has_one_static_text_and_a_decorative_animated_copy() throws Exception {
        String html = utf8("/login.html");

        org.assertj.core.api.Assertions.assertThat(html)
                .contains("<h1 class=\"headline\">")
                .contains("<span class=\"sr\">Seu GitHub vazio mente.</span>")
                .contains("<span class=\"swap\" aria-hidden=\"true\" data-first-ms=\"3000\" data-every-ms=\"6000\">")
                .contains("<span class=\"line a\">Seu GitHub vazio mente.</span>")
                .contains("<span class=\"line b\">Você não parou. Seu GitHub parou.</span>")
                .contains("<script src=\"/js/headline.js\"></script>");
        // a segunda frase so existe na copia decorativa
        org.assertj.core.api.Assertions.assertThat(html.split("Você não parou\\. Seu GitHub parou\\.", -1)).hasSize(2);
    }

    @Test
    void headline_css_reserves_the_longer_phrase_height_and_respects_reduced_motion() throws Exception {
        String css = utf8("/css/login.css");

        org.assertj.core.api.Assertions.assertThat(css)
                .contains(".headline .swap{display:grid")
                .contains(".headline .line{grid-area:1/1")
                .containsPattern("@media \\(prefers-reduced-motion:reduce\\)\\{[^}]*\\.headline");
    }

    @Test
    void headline_script_is_public_pauses_on_hover_and_focus_and_respects_reduced_motion() throws Exception {
        String js = utf8("/js/headline.js");

        org.assertj.core.api.Assertions.assertThat(js)
                .contains("prefers-reduced-motion: reduce")
                .contains("mouseenter").contains("mouseleave")
                .contains("focusin").contains("focusout");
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
