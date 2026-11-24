package com.worklog.worklog.github;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Monta o arquivo do dia (logs/AAAA/MM/AAAA-MM-DD.md). O arquivo e sempre gerado inteiro a partir dos dados,
 * entao publicar de novo nunca duplica texto.
 *
 * Todo texto do usuario (e da IA) passa por escape de &, < e >: assim um "</details>" ou "<script>"
 * aparece escrito na pagina, em vez de virar HTML e quebrar o arquivo.
 */
@Component
public class PublicationFormatter {

    // Nomes fixos em vez de Locale: o resultado nao muda com a versao do JDK.
    private static final String[] WEEKDAYS = {"Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado", "Domingo"};
    private static final String[] MONTHS = {"janeiro", "fevereiro", "março", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"};

    private static final DateTimeFormatter PATH_DATE = DateTimeFormatter.ofPattern("yyyy/MM/yyyy-MM-dd");
    private static final DateTimeFormatter COMMIT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    public PublicationDoc format(LocalDate day, String summary, List<String> themes, List<EntryLine> entries) {
        List<String> cleanThemes = themes.stream().map(PublicationFormatter::cleanTheme).filter(t -> !t.isEmpty()).toList();

        StringBuilder md = new StringBuilder();
        md.append("# ").append(title(day)).append("\n\n");
        md.append(escapeHtml(summary.replace("\r\n", "\n").strip())).append("\n\n");

        if (!cleanThemes.isEmpty()) {
            md.append("**Temas:**");
            cleanThemes.forEach(t -> md.append(" `").append(escapeHtml(t)).append('`'));
            md.append("\n\n");
        }

        if (!entries.isEmpty()) {
            md.append("<details>\n<summary>Registros do dia (").append(entries.size()).append(")</summary>\n\n");
            for (EntryLine e : entries) {
                md.append("- `").append(TIME.format(e.time())).append("` ").append(escapeHtml(oneLine(e.text()))).append('\n');
            }
            md.append("\n</details>\n\n");
        }

        md.append("<sub>Gerado pelo Worklog</sub>\n");

        return new PublicationDoc("logs/" + PATH_DATE.format(day) + ".md", md.toString(), commitMessage(day, cleanThemes));
    }

    private static String title(LocalDate day) {
        return WEEKDAYS[day.getDayOfWeek().getValue() - 1] + ", " + day.getDayOfMonth() + " de "
                + MONTHS[day.getMonthValue() - 1] + " de " + day.getYear();
    }

    private static String commitMessage(LocalDate day, List<String> themes) {
        String base = "docs(worklog): resumo de " + COMMIT_DATE.format(day);
        if (themes.isEmpty()) {
            return base;
        }
        return base + " (" + String.join(", ", themes.subList(0, Math.min(2, themes.size()))) + ")";
    }

    /** Tema vira uma palavra-chave curta: sem crase (fecharia o `codigo`) e sem quebra de linha. */
    private static String cleanTheme(String theme) {
        return oneLine(theme == null ? "" : theme.replace("`", ""));
    }

    private static String oneLine(String text) {
        return text.replaceAll("\\s+", " ").strip();
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
