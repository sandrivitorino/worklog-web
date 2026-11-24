package com.worklog.worklog.github;

/** O arquivo pronto para o GitHub: onde fica, o que contem e a mensagem do commit. */
public record PublicationDoc(String path, String content, String commitMessage) {
}
