package com.worklog.worklog.job;

/** Resultado de uma execucao do envio automatico (o agendador so registra; nada e sensivel). */
public record JobResult(int published, int skipped, int failed) {
}
