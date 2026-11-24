package com.worklog.worklog.github;

/** Autor do commit: nome e e-mail noreply do GitHub da pessoa, para o commit contar no grafico dela. */
public record CommitAuthor(String name, String email) {
}
