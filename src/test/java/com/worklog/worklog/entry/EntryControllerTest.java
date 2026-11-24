package com.worklog.worklog.entry;

import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class EntryControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    EntryRepository entries;

    @Autowired
    UserClock userClock;

    AppUser ana;

    @BeforeEach
    void setUp() {
        ana = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
    }

    private static OAuth2LoginRequestPostProcessor loggedAs(long githubId) {
        return oauth2Login().attributes(a -> a.put("id", githubId));
    }

    @Test
    void post_then_list_today() throws Exception {
        mvc.perform(post("/api/entries").with(loggedAs(10)).with(csrf())
                        .contentType("application/json").content("{\"text\":\"li sobre OAuth\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.text").value("li sobre OAuth"))
                .andExpect(jsonPath("$.time").value(matchesPattern("\\d{2}:\\d{2}")));

        mvc.perform(get("/api/entries/today").with(loggedAs(10)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].text").value("li sobre OAuth"));
    }

    @Test
    void invalid_text_is_400_json() throws Exception {
        mvc.perform(post("/api/entries").with(loggedAs(10)).with(csrf())
                        .contentType("application/json").content("{\"text\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ENTRY_INVALID"))
                .andExpect(jsonPath("$.message").isString());
    }

    @Test
    void entry_limit_is_429_json() throws Exception {
        for (int i = 0; i < 50; i++) {
            entries.save(new Entry(ana.getId(), "r" + i, Instant.now(), userClock.today(ana)));
        }

        mvc.perform(post("/api/entries").with(loggedAs(10)).with(csrf())
                        .contentType("application/json").content("{\"text\":\"mais um\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ENTRY_LIMIT"))
                .andExpect(jsonPath("$.message").isString());
    }

    @Test
    void put_and_delete_own_entry() throws Exception {
        Entry e = entries.save(new Entry(ana.getId(), "antes", Instant.now(), userClock.today(ana)));

        mvc.perform(put("/api/entries/{id}", e.getId()).with(loggedAs(10)).with(csrf())
                        .contentType("application/json").content("{\"text\":\"depois\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("depois"));

        mvc.perform(delete("/api/entries/{id}", e.getId()).with(loggedAs(10)).with(csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    void other_users_entry_is_404() throws Exception {
        users.saveAndFlush(new AppUser(11L, "bia", "11+bia@users.noreply.github.com"));
        Entry daAna = entries.save(new Entry(ana.getId(), "da ana", Instant.now(), userClock.today(ana)));

        mvc.perform(delete("/api/entries/{id}", daAna.getId()).with(loggedAs(11)).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}
