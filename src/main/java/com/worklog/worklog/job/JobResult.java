package com.worklog.worklog.job;

/** Resultado de uma execução do envio automático. */
public record JobResult(int published, int skipped, int failed) {
}
