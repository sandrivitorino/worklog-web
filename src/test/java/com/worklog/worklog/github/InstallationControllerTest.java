package com.worklog.worklog.github;

import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OAuth2ClientRequestPostProcessor;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Client;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class InstallationControllerTest {

    private static final String SESSION_TOKEN = "gho_ana";

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    GithubInstallationRepository installations;

    @MockitoBean
    GitHubAppClient github;

    AppUser ana;

    @BeforeEach
    void setUp() {
        ana = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
    }

    private static OAuth2LoginRequestPostProcessor loggedAsAna() {
        return oauth2Login()
                .attributes(a -> {
                    a.put("id", 10);
                    a.put("login", "ana");
                })
                .clientRegistration(CommonOAuth2Provider.GITHUB.getBuilder("github")
                        .clientId("cliente-falso").clientSecret("segredo-falso").build());
    }

    /** Token OAuth da pessoa guardado na sessao, como fica depois do login real. */
    private static OAuth2ClientRequestPostProcessor tokenInSession() {
        return oauth2Client("github").accessToken(new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                SESSION_TOKEN, Instant.now(), Instant.now().plusSeconds(3600)));
    }

    @Test
    void me_reports_NONE_without_installation() throws Exception {
        mvc.perform(get("/api/me").with(loggedAsAna()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.login").value("ana"))
                .andExpect(jsonPath("$.installation").value("NONE"))
                .andExpect(jsonPath("$.repo").doesNotExist())
                .andExpect(jsonPath("$.firstPublishConfirmed").value(false))
                .andExpect(jsonPath("$.installUrl").value("https://github.com/apps/worklog-teste/installations/new"));
    }

    @Test
    void me_reports_NO_REPO_when_installed_without_repo() throws Exception {
        installations.saveAndFlush(new GithubInstallation(ana.getId(), 42L));

        mvc.perform(get("/api/me").with(loggedAsAna())).andExpect(jsonPath("$.installation").value("NO_REPO"));
    }

    @Test
    void me_reports_ACTIVE_with_repo() throws Exception {
        GithubInstallation i = new GithubInstallation(ana.getId(), 42L);
        i.setRepoFullName("ana/logs");
        installations.saveAndFlush(i);

        mvc.perform(get("/api/me").with(loggedAsAna()))
                .andExpect(jsonPath("$.installation").value("ACTIVE"))
                .andExpect(jsonPath("$.repo").value("ana/logs"));
    }

    @Test
    void me_reports_BROKEN() throws Exception {
        GithubInstallation i = new GithubInstallation(ana.getId(), 42L);
        i.setRepoFullName("ana/logs");
        i.setStatus(InstallationStatus.BROKEN);
        installations.saveAndFlush(i);

        mvc.perform(get("/api/me").with(loggedAsAna())).andExpect(jsonPath("$.installation").value("BROKEN"));
    }

    @Test
    void installed_callback_links_with_the_session_token_and_redirects_home() throws Exception {
        when(github.listUserInstallations(SESSION_TOKEN)).thenReturn(List.of(new UserInstallation(42L, 10L)));

        mvc.perform(get("/github/installed").param("installation_id", "42").param("setup_action", "install").with(loggedAsAna()).with(tokenInSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));

        assertThat(installations.findByUserId(ana.getId())).get()
                .extracting(GithubInstallation::getInstallationId).isEqualTo(42L);
    }

    @Test
    void installed_callback_with_forged_id_saves_nothing() throws Exception {
        when(github.listUserInstallations(SESSION_TOKEN)).thenReturn(List.of(new UserInstallation(42L, 10L)));

        mvc.perform(get("/github/installed").param("installation_id", "999").param("setup_action", "install").with(loggedAsAna()).with(tokenInSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/?instalacao=erro"));

        verify(github).listUserInstallations(SESSION_TOKEN); // recusado pela verificacao, nao por falta de token
        assertThat(installations.findByUserId(ana.getId())).isEmpty();
    }

    @Test
    void installed_callback_without_id_just_goes_home() throws Exception {
        mvc.perform(get("/github/installed").param("setup_action", "request").with(loggedAsAna()))
                .andExpect(redirectedUrl("/"));

        verify(github, never()).listUserInstallations(anyString());
    }

    @Test
    void put_repo_outside_installation_is_400_json() throws Exception {
        installations.saveAndFlush(new GithubInstallation(ana.getId(), 42L));
        when(github.listInstallationRepos(anyLong())).thenReturn(List.of("ana/logs"));

        mvc.perform(put("/api/repo").with(loggedAsAna()).with(csrf())
                        .contentType("application/json").content("{\"repoFullName\":\"bia/outro\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPO_NOT_IN_INSTALLATION"));
    }

    @Test
    void get_repos_lists_installation_repos() throws Exception {
        installations.saveAndFlush(new GithubInstallation(ana.getId(), 42L));
        when(github.listInstallationRepos(42L)).thenReturn(List.of("ana/logs", "ana/outro"));

        mvc.perform(get("/api/repos").with(loggedAsAna()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("ana/logs"))
                .andExpect(jsonPath("$[1]").value("ana/outro"));
    }
}
