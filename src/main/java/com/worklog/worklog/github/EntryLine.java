package com.worklog.worklog.github;

import java.time.LocalTime;

/** Registro como aparece no arquivo publicado: horário local e texto. */
public record EntryLine(LocalTime time, String text) {
}
