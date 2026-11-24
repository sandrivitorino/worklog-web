package com.worklog.worklog.github;

import java.time.LocalTime;

/** Um registro do dia como aparece no arquivo publicado: horario local da pessoa e texto. */
public record EntryLine(LocalTime time, String text) {
}
