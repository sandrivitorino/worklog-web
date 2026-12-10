package com.worklog.worklog.github;

/** O GitHub não aceita mais a instalação (401 ou 404 ao pedir o token): app removido ou acesso revogado. */
public class InstallationRevokedException extends GitHubException {

    public InstallationRevokedException(String message, Throwable cause) {
        super(message, cause);
    }
}
