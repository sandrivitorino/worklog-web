package com.worklog.worklog.security;

import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CSRF como o navegador faz: recebe o cookie XSRF-TOKEN numa resposta comum e devolve o valor no cabeçalho.
 *
 * Contexto próprio (propriedade extra) de propósito: o csrf() do spring-security-test troca, para sempre,
 * o repositório de tokens do CsrfFilter por um que não grava cookie. Num contexto compartilhado com testes
 * que usam csrf(), este teste passaria ou falharia conforme a ordem de execução.
 */
@SpringBootTest(properties = "worklog.test.context=csrf-browser-flow")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CsrfBrowserFlowTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Test
    void any_response_issues_xsrf_cookie_and_header_value_is_accepted() throws Exception {
        users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
        var login = oauth2Login().attributes(a -> a.put("id", 10));

        Cookie xsrf = mvc.perform(get("/api/entries/today").with(login))
                .andExpect(status().isOk())
                .andReturn().getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrf).as("cookie XSRF-TOKEN enviado ao navegador").isNotNull();
        assertThat(xsrf.isHttpOnly()).as("o JavaScript precisa ler o cookie").isFalse();

        mvc.perform(post("/api/entries").with(login).cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType("application/json").content("{\"text\":\"x\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void wrong_header_value_is_rejected_even_with_cookie() throws Exception {
        users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
        var login = oauth2Login().attributes(a -> a.put("id", 10));
        Cookie xsrf = mvc.perform(get("/api/entries/today").with(login)).andReturn().getResponse().getCookie("XSRF-TOKEN");

        mvc.perform(post("/api/entries").with(login).cookie(xsrf).header("X-XSRF-TOKEN", "outro-valor")
                        .contentType("application/json").content("{\"text\":\"x\"}"))
                .andExpect(status().isForbidden());
    }
}
