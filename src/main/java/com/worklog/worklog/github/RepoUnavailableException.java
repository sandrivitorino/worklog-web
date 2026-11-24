package com.worklog.worklog.github;

/**
 * O token da instalacao ainda vale, mas o repositorio escolhido nao esta mais acessivel (apagado, renomeado
 * ou tirado da instalacao): o GitHub responde 404 ao gravar o arquivo. Tentar de novo nao resolve; a pessoa
 * precisa escolher o repositorio outra vez.
 */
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
