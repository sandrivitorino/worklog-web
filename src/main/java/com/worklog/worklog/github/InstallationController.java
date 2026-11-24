package com.worklog.worklog.github;

import com.worklog.worklog.security.CurrentUser;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.annotation.RegisteredOAuth2AuthorizedClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.view.RedirectView;

import java.util.List;

/** So traduz HTTP: as regras ficam no InstallationService. */
@RestController
public class InstallationController {

    private static final Logger log = LoggerFactory.getLogger(InstallationController.class);

    private final InstallationService installations;
    private final CurrentUser currentUser;
    private final String installUrl;

    public InstallationController(InstallationService installations, CurrentUser currentUser,
                                  @Value("${github.app.slug}") String slug) {
        this.installations = installations;
        this.currentUser = currentUser;
        this.installUrl = "https://github.com/apps/" + slug + "/installations/new";
    }

    /** "Setup URL" do GitHub App: o GitHub manda a pessoa para ca depois de instalar. */
    @GetMapping("/github/installed")
    public RedirectView installed(@RequestParam(name = "installation_id", required = false) Long installationId,
                                  @RequestParam(name = "setup_action", required = false) String setupAction,
                                  // Token OAuth da pessoa, lido da sessao (nunca do banco)
                                  @RegisteredOAuth2AuthorizedClient("github") OAuth2AuthorizedClient client) {
        if (installationId == null) {
            return new RedirectView("/");
        }
        if (client == null || client.getAccessToken() == null) {
            log.info("Retorno da instalacao sem token de usuario na sessao");
            return new RedirectView("/?instalacao=erro");
        }
        try {
            installations.link(currentUser.get(), installationId, client.getAccessToken().getTokenValue());
            return new RedirectView("/");
        } catch (ApiException | GitHubException e) {
            log.info("Instalacao {} nao vinculada: {}", installationId, e.getMessage());
            return new RedirectView("/?instalacao=erro");
        }
    }

    @GetMapping("/api/repos")
    public List<String> repos() {
        return installations.repos(currentUser.get());
    }

    @PutMapping("/api/repo")
    public ResponseEntity<Void> chooseRepo(@RequestBody RepoChoice body) {
        installations.chooseRepo(currentUser.get(), body.repoFullName());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/me")
    public MeDto me() {
        AppUser u = currentUser.get();
        GithubInstallation installation = installations.of(u).orElse(null);
        String state;
        if (installation == null) {
            state = "NONE";
        } else if (installation.getStatus() == InstallationStatus.BROKEN) {
            state = "BROKEN";
        } else if (installation.getRepoFullName() == null) {
            state = "NO_REPO";
        } else {
            state = "ACTIVE";
        }
        return new MeDto(u.getLogin(), state, installation == null ? null : installation.getRepoFullName(),
                u.isFirstPublishConfirmed(), installUrl);
    }

    public record RepoChoice(String repoFullName) {
    }

    public record MeDto(String login, String installation, String repo, boolean firstPublishConfirmed, String installUrl) {
    }
}
