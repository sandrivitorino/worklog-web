package com.worklog.worklog.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SettingsControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @BeforeEach
    void setUp() {
        users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
    }

    @Test
    void get_uses_hh_mm() throws Exception {
        mvc.perform(get("/api/settings").with(oauth2Login().attributes(a -> a.put("id", 10))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zone").value("America/Sao_Paulo"))
                .andExpect(jsonPath("$.publishTime").value("23:00"))
                .andExpect(jsonPath("$.autoPublish").value(true))
                .andExpect(jsonPath("$.includeEntries").value(false));
    }

    @Test
    void put_valid_and_invalid() throws Exception {
        var ana = oauth2Login().attributes(a -> a.put("id", 10));
        mvc.perform(put("/api/settings").with(ana).with(csrf()).contentType("application/json")
                        .content("{\"zone\":\"Europe/Lisbon\",\"publishTime\":\"22:30\",\"autoPublish\":false,\"includeEntries\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishTime").value("22:30"));

        mvc.perform(put("/api/settings").with(ana).with(csrf()).contentType("application/json")
                        .content("{\"zone\":\"Europe/Lisbon\",\"publishTime\":\"22:10\",\"autoPublish\":false,\"includeEntries\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SETTINGS_INVALID"));
    }
}
