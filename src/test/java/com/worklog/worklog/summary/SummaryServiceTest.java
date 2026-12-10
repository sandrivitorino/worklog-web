package com.worklog.worklog.summary;

import com.worklog.worklog.ai.AiSummary;
import com.worklog.worklog.ai.AiSummaryException;
import com.worklog.worklog.ai.GeminiService;
import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.entry.Entry;
import com.worklog.worklog.entry.EntryService;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import com.worklog.worklog.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({SummaryService.class, EntryService.class, UserClock.class, SummaryServiceTest.FixedClock.class,
        com.worklog.worklog.github.PublicationFormatter.class, com.worklog.worklog.github.InstallationService.class})
class SummaryServiceTest {

    static final Instant AGORA = Instant.parse("2026-11-24T21:00:00Z"); // 18:00 em São Paulo
    static final LocalDate HOJE = LocalDate.of(2026, 11, 24);

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(AGORA, ZoneOffset.UTC);
        }
    }

    @Autowired
    SummaryService service;

    @Autowired
    EntryService entryService;

    @Autowired
    DailySummaryRepository summaries;

    @Autowired
    AiUsageRepository usage;

    @Autowired
    AppUserRepository users;

    @MockitoBean
    GeminiService gemini;

    @MockitoBean
    com.worklog.worklog.github.GitHubAppClient github;

    AppUser ana;

    @BeforeEach
    void setUp() {
        ana = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
    }

    private static void assertApiError(Throwable e, HttpStatus status, String code) {
        assertThat(e).isInstanceOf(ApiException.class);
        assertThat(((ApiException) e).getStatus()).isEqualTo(status);
        assertThat(((ApiException) e).getCode()).isEqualTo(code);
    }

    private int quotaUsed() {
        return usage.findById(new AiUsage.Key(ana.getId(), HOJE)).map(AiUsage::getCount).orElse(0);
    }

    private DailySummary published(String text) {
        DailySummary s = summaries.findByUserIdAndDay(ana.getId(), HOJE).orElseGet(() -> new DailySummary(ana.getId(), HOJE));
        s.setText(text);
        s.setStatus(SummaryStatus.PUBLISHED);
        s.setPublishedAt(AGORA);
        s.setCommitSha("c1");
        return summaries.saveAndFlush(s);
    }

    @Test
    void generate_ai_creates_draft_and_counts_usage() {
        entryService.add(ana, "li sobre OAuth");
        entryService.add(ana, "estudei GitHub Apps");
        when(gemini.generateSummary(List.of("li sobre OAuth", "estudei GitHub Apps")))
                .thenReturn(new AiSummary("Hoje estudei OAuth e GitHub Apps.", List.of("oauth", "github-apps")));

        DailySummary s = service.generate(ana, false);

        assertThat(s.getDay()).isEqualTo(HOJE);
        assertThat(s.getText()).isEqualTo("Hoje estudei OAuth e GitHub Apps.");
        assertThat(SummaryService.themesOf(s)).containsExactly("oauth", "github-apps");
        assertThat(s.getStatus()).isEqualTo(SummaryStatus.DRAFT);
        assertThat(quotaUsed()).isEqualTo(1);
    }

    @Test
    void fourth_ai_generation_is_429_and_plain_still_works() {
        entryService.add(ana, "li sobre OAuth");
        when(gemini.generateSummary(anyList())).thenReturn(new AiSummary("Resumo.", List.of()));
        for (int i = 0; i < 3; i++) {
            service.generate(ana, false);
        }

        assertThatThrownBy(() -> service.generate(ana, false))
                .satisfies(e -> assertApiError(e, HttpStatus.TOO_MANY_REQUESTS, "AI_QUOTA"));
        assertThat(quotaUsed()).isEqualTo(3);

        DailySummary plain = service.generate(ana, true);
        assertThat(plain.getText()).isEqualTo("- li sobre OAuth");
        assertThat(quotaUsed()).isEqualTo(3);
    }

    @Test
    void plain_list_has_one_line_per_entry_no_themes_and_no_ai_call() {
        entryService.add(ana, "li sobre OAuth");
        entryService.add(ana, "estudei\nGitHub Apps");

        DailySummary s = service.generate(ana, true);

        assertThat(s.getText()).isEqualTo("- li sobre OAuth\n- estudei GitHub Apps");
        assertThat(SummaryService.themesOf(s)).isEmpty();
        verify(gemini, never()).generateSummary(anyList());
        assertThat(quotaUsed()).isZero();
    }

    /** 6 registros de 2000 caracteres já passavam de 10.000 e a lista simples não era salva. */
    @Test
    void plain_list_of_the_largest_allowed_day_is_saved_and_editable() {
        for (int i = 0; i < 50; i++) {
            entryService.add(ana, String.valueOf((char) ('a' + i % 26)).repeat(2000));
        }

        DailySummary s = service.generate(ana, true);
        summaries.flush();

        assertThat(summaries.findById(s.getId()).orElseThrow().getText()).hasSize(50 * 2002 + 49);
        assertThat(service.edit(ana, s.getText() + " fim").getText()).endsWith(" fim");
        summaries.flush();
    }

    @Test
    void ai_failure_keeps_previous_draft_and_does_not_count() {
        entryService.add(ana, "li sobre OAuth");
        when(gemini.generateSummary(anyList())).thenReturn(new AiSummary("Primeiro rascunho.", List.of("oauth")));
        service.generate(ana, false);
        when(gemini.generateSummary(anyList())).thenThrow(new AiSummaryException("A IA devolveu uma resposta vazia."));

        assertThatThrownBy(() -> service.generate(ana, false))
                .satisfies(e -> assertApiError(e, HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE"));

        DailySummary s = service.today(ana).orElseThrow();
        assertThat(s.getText()).isEqualTo("Primeiro rascunho.");
        assertThat(SummaryService.themesOf(s)).containsExactly("oauth");
        assertThat(quotaUsed()).isEqualTo(1);
    }

    @Test
    void generate_without_entries_is_409() {
        assertThatThrownBy(() -> service.generate(ana, false))
                .satisfies(e -> assertApiError(e, HttpStatus.CONFLICT, "NO_ENTRIES"));
        assertThatThrownBy(() -> service.generate(ana, true))
                .satisfies(e -> assertApiError(e, HttpStatus.CONFLICT, "NO_ENTRIES"));
        verify(gemini, never()).generateSummary(anyList());
    }

    @Test
    void regenerate_updates_same_row() {
        entryService.add(ana, "li sobre OAuth");
        when(gemini.generateSummary(anyList()))
                .thenReturn(new AiSummary("Um.", List.of()))
                .thenReturn(new AiSummary("Dois.", List.of()));

        Long first = service.generate(ana, false).getId();
        DailySummary second = service.generate(ana, false);

        assertThat(second.getId()).isEqualTo(first);
        assertThat(second.getText()).isEqualTo("Dois.");
        assertThat(summaries.count()).isEqualTo(1);
    }

    @Test
    void regenerating_a_published_summary_marks_it_altered() {
        entryService.add(ana, "li sobre OAuth");
        published("Publicado.");
        when(gemini.generateSummary(anyList())).thenReturn(new AiSummary("Novo.", List.of()));

        DailySummary s = service.generate(ana, false);

        assertThat(s.getStatus()).isEqualTo(SummaryStatus.PUBLISHED);
        assertThat(s.isAlteredAfterPublish()).isTrue();
    }

    @Test
    void edit_changes_text_and_marks_altered_when_published() {
        published("Publicado.");

        DailySummary s = service.edit(ana, "  Texto revisado.  ");

        assertThat(s.getText()).isEqualTo("Texto revisado.");
        assertThat(s.isAlteredAfterPublish()).isTrue();
    }

    @Test
    void edit_draft_does_not_mark_altered() {
        entryService.add(ana, "li sobre OAuth");
        service.generate(ana, true);

        DailySummary s = service.edit(ana, "Meu texto.");

        assertThat(s.getStatus()).isEqualTo(SummaryStatus.DRAFT);
        assertThat(s.isAlteredAfterPublish()).isFalse();
    }

    @Test
    void edit_without_summary_creates_a_draft_and_rejects_blank() {
        assertThat(service.edit(ana, "Escrevi eu mesma.").getStatus()).isEqualTo(SummaryStatus.DRAFT);
        assertThatThrownBy(() -> service.edit(ana, "  "))
                .satisfies(e -> assertApiError(e, HttpStatus.BAD_REQUEST, "SUMMARY_INVALID"));
    }

    @Test
    void adding_or_deleting_an_entry_after_publish_marks_altered() {
        Entry e = entryService.add(ana, "li sobre OAuth");
        published("Publicado.");

        entryService.add(ana, "mais um");
        assertThat(service.today(ana).orElseThrow().isAlteredAfterPublish()).isTrue();

        DailySummary s = service.today(ana).orElseThrow();
        s.setAlteredAfterPublish(false);
        summaries.saveAndFlush(s);

        entryService.delete(ana, e.getId());
        assertThat(service.today(ana).orElseThrow().isAlteredAfterPublish()).isTrue();
    }

    @Test
    void entry_change_on_a_draft_day_does_not_mark_altered() {
        entryService.add(ana, "li sobre OAuth");
        service.generate(ana, true);

        entryService.add(ana, "mais um");

        assertThat(service.today(ana).orElseThrow().isAlteredAfterPublish()).isFalse();
    }


    @Test
    void empty_themes_stay_empty_list() {
        entryService.add(ana, "li sobre OAuth");
        when(gemini.generateSummary(anyList())).thenReturn(new AiSummary("Resumo.", List.of()));

        DailySummary s = service.generate(ana, false);

        assertThat(SummaryService.themesOf(s)).isEmpty();
    }

    @Test
    void commas_inside_a_theme_do_not_split_it() {
        entryService.add(ana, "li sobre OAuth");
        when(gemini.generateSummary(anyList())).thenReturn(new AiSummary("Resumo.", List.of("oauth, pkce", "jwt")));

        assertThat(SummaryService.themesOf(service.generate(ana, false))).containsExactly("oauth pkce", "jwt");
    }
}
