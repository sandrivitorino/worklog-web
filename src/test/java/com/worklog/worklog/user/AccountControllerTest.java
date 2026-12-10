package com.worklog.worklog.user;

import com.worklog.worklog.entry.Entry;
import com.worklog.worklog.entry.EntryRepository;
import com.worklog.worklog.github.GithubInstallation;
import com.worklog.worklog.github.GithubInstallationRepository;
import com.worklog.worklog.summary.DailySummary;
import com.worklog.worklog.summary.DailySummaryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** "Apagar minha conta": a politica de privacidade promete isso, então o sistema precisa cumprir. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AccountControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    EntryRepository entries;

    @Autowired
    DailySummaryRepository summaries;

    @Autowired
    GithubInstallationRepository installations;

    @Test
    void delete_me_removes_the_person_and_all_her_data_but_not_others() throws Exception {
        AppUser ana = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
        AppUser bia = users.saveAndFlush(new AppUser(11L, "bia", "11+bia@users.noreply.github.com"));
        LocalDate dia = LocalDate.of(2026, 11, 24);
        entries.saveAndFlush(new Entry(ana.getId(), "da ana", Instant.now(), dia));
        entries.saveAndFlush(new Entry(bia.getId(), "da bia", Instant.now(), dia));
        summaries.saveAndFlush(new DailySummary(ana.getId(), dia));
        installations.saveAndFlush(new GithubInstallation(ana.getId(), 42L));

        mvc.perform(delete("/api/me").with(oauth2Login().attributes(a -> a.put("id", 10))).with(csrf()))
                .andExpect(status().isNoContent());

        assertThat(users.findById(ana.getId())).isEmpty();
        assertThat(entries.findAll()).extracting(Entry::getUserId).containsExactly(bia.getId());
        assertThat(summaries.findAll()).isEmpty();
        assertThat(installations.findAll()).isEmpty();
        assertThat(users.findById(bia.getId())).isPresent();
    }

    @Test
    void delete_me_needs_csrf() throws Exception {
        users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));

        mvc.perform(delete("/api/me").with(oauth2Login().attributes(a -> a.put("id", 10))))
                .andExpect(status().isForbidden());
    }
}
