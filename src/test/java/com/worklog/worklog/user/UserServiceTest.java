package com.worklog.worklog.user;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(UserService.class)
class UserServiceTest {

    @Autowired
    UserService userService;

    @Autowired
    AppUserRepository users;

    @Test
    void upsertFromGitHub_creates_then_updates_login() {
        AppUser criado = userService.upsertFromGitHub(583231L, "ana");

        assertThat(criado.getId()).isNotNull();
        assertThat(criado.getLogin()).isEqualTo("ana");
        assertThat(criado.getNoreplyEmail()).isEqualTo("583231+ana@users.noreply.github.com");

        AppUser atualizado = userService.upsertFromGitHub(583231L, "ana-silva");

        assertThat(atualizado.getId()).isEqualTo(criado.getId());
        assertThat(atualizado.getLogin()).isEqualTo("ana-silva");
        assertThat(atualizado.getNoreplyEmail()).isEqualTo("583231+ana-silva@users.noreply.github.com");
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void returning_user_keeps_settings() {
        AppUser u = userService.upsertFromGitHub(7L, "bia");
        u.setZone("Europe/Lisbon");
        u.setFirstPublishConfirmed(true);
        users.saveAndFlush(u);

        AppUser deNovo = userService.upsertFromGitHub(7L, "bia");

        assertThat(deNovo.getZone()).isEqualTo("Europe/Lisbon");
        assertThat(deNovo.isFirstPublishConfirmed()).isTrue();
    }
}
