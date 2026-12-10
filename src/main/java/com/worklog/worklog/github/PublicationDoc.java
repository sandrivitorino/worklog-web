package com.worklog.worklog.github;

/** Arquivo pronto para o GitHub: caminho, conteúdo e mensagem do commit. */
public record PublicationDoc(String path, String content, String commitMessage) {
}
