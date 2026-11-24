package com.worklog.worklog.github;

/**
 * O GitHub nao aceita mais a instalacao (app removido ou acesso revogado: 401/404 ao pedir o token).
 * Quem recebe marca a instalacao como BROKEN e pede para a pessoa instalar de novo; nada e apagado.
 */
public class InstallationRevokedException extends GitHubException {

    public InstallationRevokedException(String message, Throwable cause) {
        super(message, cause);
    }
}
