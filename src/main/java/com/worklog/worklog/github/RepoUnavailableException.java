package com.worklog.worklog.github;

/** O token vale, mas o repositório não (404 ao gravar): foi apagado, renomeado ou tirado da instalação. */
public class RepoUnavailableException extends GitHubException {

    private final String repo;

    public RepoUnavailableException(String repo, Throwable cause) {
        super("O repositório " + repo + " não está mais acessível ao Worklog (apagado, renomeado ou fora da "
                + "instalação). Escolha o repositório de novo.", cause);
        this.repo = repo;
    }

    public String getRepo() {
        return repo;
    }
}
