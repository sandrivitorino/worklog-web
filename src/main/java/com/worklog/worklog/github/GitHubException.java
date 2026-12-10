package com.worklog.worklog.github;

/** Falha ao falar com o GitHub. A mensagem pode ir direto para a tela. */
public class GitHubException extends RuntimeException {

    public GitHubException(String message) {
        super(message);
    }

    public GitHubException(String message, Throwable cause) {
        super(message, cause);
    }
}
