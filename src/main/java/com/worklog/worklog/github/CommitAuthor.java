package com.worklog.worklog.github;

/** Autor do commit: nome e e-mail noreply da pessoa, para o commit contar no gráfico dela. */
public record CommitAuthor(String name, String email) {
}
