package com.worklog.worklog.github;

/** Lancada quando nao foi possivel publicar o log no GitHub. A mensagem pode ser mostrada ao usuario. */
public class GitHubException extends RuntimeException {

    public GitHubException(String message) {
        super(message);
    }

    public GitHubException(String message, Throwable cause) {
        super(message, cause);
    }
}
