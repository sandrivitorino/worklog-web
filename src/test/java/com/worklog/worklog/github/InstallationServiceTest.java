package com.worklog.worklog.github;

import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import com.worklog.worklog.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(InstallationService.class)
class InstallationServiceTest {

    @Autowired
    InstallationService service;

    @Autowired
    GithubInstallationRepository installations;

    @Autowired
    AppUserRepository users;

    @MockitoBean
    GitHubAppClient github;

    AppUser ana;

    @BeforeEach
    void setUp() {
        ana = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
    }

    private static void assertApiError(Throwable e, HttpStatus status, String code) {
        assertThat(e).isInstanceOf(ApiException.class);
        assertThat(((ApiException) e).getStatus()).isEqualTo(status);
        assertThat(((ApiException) e).getCode()).isEqualTo(code);
    }

    // Seguranca: o installation_id vem da URL e pode ser forjado.

    @Test
    void link_rejects_installation_not_in_users_list() {
        when(github.listUserInstallations("gho_ana")).thenReturn(List.of(mine(1L), mine(2L)));

        assertThatThrownBy(() -> service.link(ana, 999L, "gho_ana"))
                .satisfies(e -> assertApiError(e, HttpStatus.FORBIDDEN, "INSTALLATION_NOT_YOURS"));
        assertThat(installations.count()).isZero();
    }

    @Test
    void link_saves_when_id_in_users_list() {
        when(github.listUserInstallations("gho_ana")).thenReturn(List.of(mine(1L), mine(42L)));

        service.link(ana, 42L, "gho_ana");

        GithubInstallation saved = service.of(ana).orElseThrow();
        assertThat(saved.getInstallationId()).isEqualTo(42L);
        assertThat(saved.getStatus()).isEqualTo(InstallationStatus.ACTIVE);
        assertThat(saved.getRepoFullName()).isNull();
    }

    @Test
    void relink_replaces_existing_row_and_resets_repo() {
        when(github.listUserInstallations("gho_ana")).thenReturn(List.of(mine(42L), mine(43L)));
        service.link(ana, 42L, "gho_ana");
        GithubInstallation first = service.of(ana).orElseThrow();
        first.setRepoFullName("ana/logs");
        first.setStatus(InstallationStatus.BROKEN);
        installations.saveAndFlush(first);

        service.link(ana, 43L, "gho_ana");

        assertThat(installations.count()).isEqualTo(1);
        GithubInstallation now = service.of(ana).orElseThrow();
        assertThat(now.getInstallationId()).isEqualTo(43L);
        assertThat(now.getStatus()).isEqualTo(InstallationStatus.ACTIVE);
        assertThat(now.getRepoFullName()).isNull();
    }

    /** Revisao final + decisao da autora: so instalacoes da conta pessoal (organizacoes ficam de fora). */
    @Test
    void link_rejects_installation_owned_by_an_organization() {
        when(github.listUserInstallations("gho_ana")).thenReturn(List.of(new UserInstallation(77L, 900L)));

        assertThatThrownBy(() -> service.link(ana, 77L, "gho_ana"))
                .satisfies(e -> assertApiError(e, HttpStatus.FORBIDDEN, "INSTALLATION_NOT_PERSONAL"));
        assertThat(installations.count()).isZero();
    }

    private static UserInstallation mine(long id) {
        return new UserInstallation(id, 10L);
    }

    @Test
    void chooseRepo_rejects_repo_outside_installation() {
        linked(42L);
        when(github.listInstallationRepos(42L)).thenReturn(List.of("ana/logs"));

        assertThatThrownBy(() -> service.chooseRepo(ana, "bia/repo-da-bia"))
                .satisfies(e -> assertApiError(e, HttpStatus.BAD_REQUEST, "REPO_NOT_IN_INSTALLATION"));
        assertThat(service.of(ana).orElseThrow().getRepoFullName()).isNull();
    }

    @Test
    void chooseRepo_saves_repo_from_installation_list() {
        linked(42L);
        when(github.listInstallationRepos(42L)).thenReturn(List.of("ana/Logs", "ana/outro"));

        service.chooseRepo(ana, "ana/logs"); // nomes no GitHub nao diferenciam maiusculas

        assertThat(service.of(ana).orElseThrow().getRepoFullName()).isEqualTo("ana/Logs");
    }

    @Test
    void repos_without_installation_is_409() {
        assertThatThrownBy(() -> service.repos(ana))
                .satisfies(e -> assertApiError(e, HttpStatus.CONFLICT, "NO_INSTALLATION"));
    }

    // Review Focus 3: instalacao removida no GitHub.

    @Test
    void revoked_installation_is_marked_broken() {
        linked(42L);
        when(github.listInstallationRepos(42L)).thenThrow(new InstallationRevokedException("perdeu acesso", null));

        assertThatThrownBy(() -> service.repos(ana)).isInstanceOf(InstallationRevokedException.class);
        assertThat(service.of(ana).orElseThrow().getStatus()).isEqualTo(InstallationStatus.BROKEN);
    }

    private void linked(long installationId) {
        installations.saveAndFlush(new GithubInstallation(ana.getId(), installationId));
    }
}
