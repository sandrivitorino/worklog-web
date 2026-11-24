package com.worklog.worklog.summary;

import com.worklog.worklog.ai.GeminiService;
import com.worklog.worklog.entry.Entry;
import com.worklog.worklog.entry.EntryRepository;
import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.github.GitHubAppClient;
import com.worklog.worklog.github.GitHubException;
import com.worklog.worklog.github.GithubInstallation;
import com.worklog.worklog.github.GithubInstallationRepository;
import com.worklog.worklog.github.PublishResult;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SummaryControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    EntryRepository entries;

    @Autowired
    GithubInstallationRepository installations;

    @Autowired
    UserClock userClock;

    @MockitoBean
    GitHubAppClient github;

    @MockitoBean
    GeminiService gemini;

    AppUser ana;

    @BeforeEach
    void setUp() {
        ana = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
        GithubInstallation i = new GithubInstallation(ana.getId(), 42L);
        i.setRepoFullName("ana/logs");
        installations.saveAndFlush(i);
        entries.save(new Entry(ana.getId(), "li sobre OAuth", Instant.now(), userClock.today(ana)));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor ana() {
        return oauth2Login().attributes(a -> a.put("id", 10));
    }

    @Test
    void today_without_summary_is_status_none() throws Exception {
        mvc.perform(get("/api/summary/today").with(ana()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NONE"))
                .andExpect(jsonPath("$.quotaMax").value(3));
    }

    @Test
    void plain_generate_then_first_publish_needs_confirmation() throws Exception {
        mvc.perform(post("/api/summary/today/generate").param("mode", "plain").with(ana()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("- li sobre OAuth"))
                .andExpect(jsonPath("$.status").value("DRAFT"));

        mvc.perform(post("/api/summary/today/publish").with(ana()).with(csrf())
                        .contentType("application/json").content("{\"confirmFirst\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FIRST_PUBLISH_CONFIRMATION_REQUIRED"));

        when(github.upsertFile(anyLong(), anyString(), any(), any())).thenReturn(new PublishResult("c1"));
        mvc.perform(post("/api/summary/today/publish").with(ana()).with(csrf())
                        .contentType("application/json").content("{\"confirmFirst\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.commitSha").value("c1"))
                .andExpect(jsonPath("$.alreadyUpToDate").value(false));

        mvc.perform(get("/api/summary/today").with(ana()))
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.commitSha").value("c1"));
    }

    @Test
    void github_failure_is_502_with_the_client_message() throws Exception {
        mvc.perform(put("/api/summary/today").with(ana()).with(csrf())
                .contentType("application/json").content("{\"text\":\"Meu resumo.\"}")).andExpect(status().isOk());
        when(github.upsertFile(anyLong(), anyString(), any(), any()))
                .thenThrow(new GitHubException("Não consegui publicar no GitHub agora. Tente novamente mais tarde."));

        mvc.perform(post("/api/summary/today/publish").with(ana()).with(csrf())
                        .contentType("application/json").content("{\"confirmFirst\":true}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("GITHUB_ERROR"))
                .andExpect(jsonPath("$.message").value("Não consegui publicar no GitHub agora. Tente novamente mais tarde."));
    }

    @Test
    void missing_repository_is_409_repo_unavailable() throws Exception {
        mvc.perform(put("/api/summary/today").with(ana()).with(csrf())
                .contentType("application/json").content("{\"text\":\"Meu resumo.\"}")).andExpect(status().isOk());
        when(github.upsertFile(anyLong(), anyString(), any(), any()))
                .thenThrow(new com.worklog.worklog.github.RepoUnavailableException("ana/logs", null));

        mvc.perform(post("/api/summary/today/publish").with(ana()).with(csrf())
                        .contentType("application/json").content("{\"confirmFirst\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPO_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("ana/logs")));

        mvc.perform(get("/api/me").with(ana())).andExpect(jsonPath("$.installation").value("NO_REPO"));
    }

    @Test
    void invalid_mode_is_400() throws Exception {
        mvc.perform(post("/api/summary/today/generate").param("mode", "magic").with(ana()).with(csrf()))
                .andExpect(status().isBadRequest());
    }
}
