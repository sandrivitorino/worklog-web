package com.worklog.worklog.github;

import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Liga a instalação do GitHub App à pessoa e guarda o repositório escolhido. O installation_id chega pela URL
 * e pode ser forjado: só é aceito se aparecer em GET /user/installations, consultado com o token da própria
 * pessoa, e se a instalação for da conta pessoal dela. O repositório também precisa ser da instalação.
 */
@Service
public class InstallationService {

    private final GithubInstallationRepository installations;
    private final GitHubAppClient github;

    public InstallationService(GithubInstallationRepository installations, GitHubAppClient github) {
        this.installations = installations;
        this.github = github;
    }

    @Transactional
    public void link(AppUser u, long installationId, String userAccessToken) {
        UserInstallation found = github.listUserInstallations(userAccessToken).stream()
                .filter(i -> i.id() == installationId)
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "INSTALLATION_NOT_YOURS",
                        "Essa instalação não pertence à sua conta do GitHub."));
        // Só conta pessoal: numa organização, ela poderia escolher um repositório em que não pode escrever.
        if (found.accountId() != u.getGithubId()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "INSTALLATION_NOT_PERSONAL",
                    "Por enquanto, o Worklog só funciona com repositórios da sua conta pessoal. "
                            + "Instale o app na sua conta, não na de uma organização.");
        }
        GithubInstallation installation = installations.findByUserId(u.getId())
                .orElseGet(() -> new GithubInstallation(u.getId(), installationId));
        installation.setInstallationId(installationId);
        installation.setRepoFullName(null);
        installation.setStatus(InstallationStatus.ACTIVE);
        installations.save(installation);
    }

    /** Repositórios que a instalação enxerga. Se o acesso acabou, marca a instalação como quebrada. */
    public List<String> repos(AppUser u) {
        GithubInstallation installation = requireInstallation(u);
        try {
            return github.listInstallationRepos(installation.getInstallationId());
        } catch (InstallationRevokedException e) {
            markBroken(u);
            throw e;
        }
    }

    public void chooseRepo(AppUser u, String repoFullName) {
        String wanted = repoFullName == null ? "" : repoFullName.strip();
        // O GitHub não diferencia maiúsculas no nome; vale a grafia que ele devolve.
        String canonical = repos(u).stream()
                .filter(r -> r.equalsIgnoreCase(wanted))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "REPO_NOT_IN_INSTALLATION",
                        "Esse repositório não está liberado para o Worklog. Escolha um da lista."));
        GithubInstallation installation = requireInstallation(u);
        installation.setRepoFullName(canonical);
        installation.setStatus(InstallationStatus.ACTIVE);
        installations.save(installation);
    }

    public Optional<GithubInstallation> of(AppUser u) {
        return installations.findByUserId(u.getId());
    }

    /** O GitHub recusou a instalação. Registros e resumos ficam como estão. */
    public void markBroken(AppUser u) {
        installations.findByUserId(u.getId()).ifPresent(i -> {
            i.setStatus(InstallationStatus.BROKEN);
            installations.save(i);
        });
    }

    /** O repositório escolhido sumiu: a pessoa volta a escolher (NO_REPO). */
    public void clearRepo(AppUser u) {
        installations.findByUserId(u.getId()).ifPresent(i -> {
            i.setRepoFullName(null);
            installations.save(i);
        });
    }

    private GithubInstallation requireInstallation(AppUser u) {
        return of(u).orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NO_INSTALLATION",
                "Instale o Worklog no GitHub antes de escolher o repositório."));
    }
}
