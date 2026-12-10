package com.worklog.worklog.ai;

import java.util.List;

/** Resumo de um parágrafo e até 5 temas curtos, em minúsculas. */
public record AiSummary(String summary, List<String> themes) {
}
