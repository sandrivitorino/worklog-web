package com.worklog.worklog.ai;

import java.util.List;

/** O que a IA devolve: um paragrafo de resumo e ate 5 temas curtos em minusculas. */
public record AiSummary(String resumo, List<String> temas) {
}
