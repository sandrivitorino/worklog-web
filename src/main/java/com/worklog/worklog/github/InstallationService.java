package com.worklog.worklog.github;

import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Vincula a instalacao do GitHub App a pessoa e guarda o repositorio escolhido.
 *
 * Regra de seguranca central: o installation_id chega como parametro de URL e pode ser forjado. Antes de
 * salvar, perguntamos ao GitHub (com o token da propria pessoa) quais instalacoes ela enxerga, e so aceitamos
 * um id dessa lista. O mesmo vale para o repositorio: ele precisa estar entre os da instalacao.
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
        List<Long> visible = github.listUserInstallationIds(userAccessToken);
        if (!visible.contains(installationId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "INSTALLATION_NOT_YOURS",
                    "Essa instalacao nao pertence a sua conta do GitHub.");
        }
        GithubInstallation installation = installations.findByUserId(u.getId())
                .orElseGet(() -> new GithubInstallation(u.getId(), installationId));
        installation.setInstallationId(installationId);
        installation.setRepoFullName(null);
        installation.setStatus(InstallationStatus.ACTIVE);
        installations.save(installation);
    }

    /** Repositorios que a instalacao enxerga. Se o GitHub disser que o acesso acabou, marca a instalacao como quebrada. */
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
        // Nomes de repositorio no GitHub nao diferenciam maiusculas; guardamos a grafia que o GitHub devolve.
        String canonical = repos(u).stream()
                .filter(r -> r.equalsIgnoreCase(wanted))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "REPO_NOT_IN_INSTALLATION",
                        "Esse repositorio nao esta liberado para o Worklog. Escolha um da lista."));
        GithubInstallation installation = requireInstallation(u);
        installation.setRepoFullName(canonical);
        installation.setStatus(InstallationStatus.ACTIVE);
        installations.save(installation);
    }

    public Optional<GithubInstallation> of(AppUser u) {
        return installations.findByUserId(u.getId());
    }

    /** Chamado quando o GitHub recusa a instalacao (Review Focus 3). Registros e resumos nao sao tocados. */
    public void markBroken(AppUser u) {
        installations.findByUserId(u.getId()).ifPresent(i -> {
            i.setStatus(InstallationStatus.BROKEN);
            installations.save(i);
        });
    }

    private GithubInstallation requireInstallation(AppUser u) {
        return of(u).orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NO_INSTALLATION",
                "Instale o Worklog no GitHub antes de escolher o repositorio."));
    }
}
