package com.worklog.worklog.github;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PublicationFormatterTest {

    private static final LocalDate DIA = LocalDate.of(2026, 11, 24); // uma terca-feira
    private static final List<String> TEMAS = List.of("oauth", "github-apps", "testes");
    private static final List<EntryLine> DOIS_REGISTROS = List.of(
            new EntryLine(LocalTime.of(10, 12), "li sobre OAuth"),
            new EntryLine(LocalTime.of(14, 40), "estudei GitHub Apps"));

    private final PublicationFormatter formatter = new PublicationFormatter();

    @Test
    void path_is_one_folder_per_month() {
        assertThat(formatter.format(DIA, "Resumo.", TEMAS, List.of()).path()).isEqualTo("logs/2026/11/2026-11-24.md");
    }

    @Test
    void commit_message_uses_first_two_themes() {
        assertThat(formatter.format(DIA, "Resumo.", TEMAS, List.of()).commitMessage())
                .isEqualTo("docs(worklog): resumo de 24/11/2026 (oauth, github-apps)");
    }

    @Test
    void commit_message_without_themes_has_no_parentheses() {
        assertThat(formatter.format(DIA, "Resumo.", List.of(), List.of()).commitMessage())
                .isEqualTo("docs(worklog): resumo de 24/11/2026");
    }

    @Test
    void content_has_title_summary_themes_and_footer() {
        String content = formatter.format(DIA, "Hoje estudei OAuth e GitHub Apps.", TEMAS, List.of()).content();

        assertThat(content).startsWith("# Terça, 24 de novembro de 2026\n");
        assertThat(content).contains("\nHoje estudei OAuth e GitHub Apps.\n");
        assertThat(content).contains("**Temas:** `oauth` `github-apps` `testes`");
        assertThat(content).endsWith("<sub>Gerado pelo Worklog</sub>\n");
        assertThat(content).doesNotContain("<details>");
    }

    @Test
    void no_themes_line_when_themes_are_empty() {
        String content = formatter.format(DIA, "Resumo.", List.of(), List.of()).content();

        assertThat(content).doesNotContain("Temas");
    }

    @Test
    void entries_block_only_when_entries_given() {
        String content = formatter.format(DIA, "Resumo.", TEMAS, DOIS_REGISTROS).content();

        assertThat(content).contains("<details>\n<summary>Registros do dia (2)</summary>\n\n");
        assertThat(content).contains("- `10:12` li sobre OAuth\n- `14:40` estudei GitHub Apps\n");
        assertThat(content).contains("\n</details>\n");
    }

    @Test
    void weekday_and_month_in_portuguese_without_leading_zero() {
        assertThat(formatter.format(LocalDate.of(2026, 11, 29), "R.", List.of(), List.of()).content())
                .startsWith("# Domingo, 29 de novembro de 2026\n");
        assertThat(formatter.format(LocalDate.of(2026, 3, 2), "R.", List.of(), List.of()).content())
                .startsWith("# Segunda, 2 de março de 2026\n");
        assertThat(formatter.format(LocalDate.of(2026, 3, 7), "R.", List.of(), List.of()).content())
                .startsWith("# Sábado, 7 de março de 2026\n");
    }

    // Review Focus 1: texto do usuario nunca quebra o arquivo publicado.

    @Test
    void html_in_summary_and_entries_is_shown_literally() {
        String perigoso = "</details><script>x</script>";
        String content = formatter.format(DIA, "Resumo " + perigoso, TEMAS,
                List.of(new EntryLine(LocalTime.of(9, 0), "registro " + perigoso))).content();

        assertThat(content).contains("Resumo &lt;/details&gt;&lt;script&gt;x&lt;/script&gt;");
        assertThat(content).contains("registro &lt;/details&gt;&lt;script&gt;x&lt;/script&gt;");
        assertThat(content).doesNotContain("<script>");
        assertThat(count(content, "<details>")).isEqualTo(1);
        assertThat(count(content, "</details>")).isEqualTo(1);
    }

    @Test
    void ampersand_is_escaped_so_entities_typed_by_the_user_stay_literal() {
        String content = formatter.format(DIA, "Escrevi &lt; e R&D", List.of(), List.of()).content();

        assertThat(content).contains("Escrevi &amp;lt; e R&amp;D");
    }

    @Test
    void newline_inside_an_entry_becomes_a_space() {
        String content = formatter.format(DIA, "R.", List.of(),
                List.of(new EntryLine(LocalTime.of(9, 5), "linha um\nlinha dois\r\n- falso item"))).content();

        assertThat(content).contains("- `09:05` linha um linha dois - falso item\n");
    }

    @Test
    void backticks_emoji_and_accents_are_kept() {
        String texto = "usei `git rebase` 🚀 com atenção";
        String content = formatter.format(DIA, texto, List.of(),
                List.of(new EntryLine(LocalTime.of(9, 0), texto))).content();

        assertThat(content).contains("\n" + texto + "\n");
        assertThat(content).contains("- `09:00` " + texto + "\n");
    }

    @Test
    void themes_cannot_break_the_code_span_or_the_commit_message() {
        PublicationDoc doc = formatter.format(DIA, "R.", List.of("o`auth", "git\nhub", "  ", "<b>"), List.of());

        assertThat(doc.content()).contains("**Temas:** `oauth` `git hub` `&lt;b&gt;`");
        assertThat(doc.commitMessage()).isEqualTo("docs(worklog): resumo de 24/11/2026 (oauth, git hub)");
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
    }
}
