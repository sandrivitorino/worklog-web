package com.worklog.worklog.job;

import com.worklog.worklog.ai.AiSummary;
import com.worklog.worklog.ai.AiSummaryException;
import com.worklog.worklog.github.GitHubException;
import com.worklog.worklog.github.InstallationRevokedException;
import com.worklog.worklog.github.InstallationStatus;
import com.worklog.worklog.github.PublicationDoc;
import com.worklog.worklog.github.PublishResult;
import com.worklog.worklog.summary.DailySummary;
import com.worklog.worklog.summary.SummaryStatus;
import com.worklog.worklog.user.AppUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(JobTestSupport.FixedClock.class)
class PublishJobServiceTest extends JobTestSupport {

    static final String SP = "America/Sao_Paulo";

    @Autowired
    PublishJobService job;

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void stubs() {
        when(github.upsertFile(anyLong(), anyString(), any(), any())).thenReturn(new PublishResult("novo"));
        when(gemini.gerarResumo(anyList())).thenReturn(new AiSummary("Resumo da IA.", List.of("tema")));
    }

    private DailySummary summaryOf(AppUser u) {
        return summaries.findByUserIdAndDay(u.getId(), userClock.today(u)).orElseThrow();
    }

    private void verifyPublishedTo(String repo, int times) {
        verify(github, times(times)).upsertFile(anyLong(), eq(repo), any(), any());
    }

    @Test
    void publishes_only_due_users() {
        AppUser due = person(1, SP, LocalTime.of(23, 0));                // 23:30 >= 23:00
        AppUser early = person(2, SP, LocalTime.of(23, 45));             // 23:30 < 23:45
        AppUser unconfirmed = person(3, SP, LocalTime.of(23, 0));
        unconfirmed.setFirstPublishConfirmed(false);
        users.saveAndFlush(unconfirmed);
        AppUser noEntries = person(4, SP, LocalTime.of(23, 0));
        entries.deleteAll(entries.findByUserIdAndDayOrderByCreatedAtAscIdAsc(noEntries.getId(), userClock.today(noEntries)));
        AppUser broken = person(5, SP, LocalTime.of(23, 0));
        setInstallation(broken, InstallationStatus.BROKEN);
        AppUser alreadyPublished = person(6, SP, LocalTime.of(23, 0));
        setSummary(alreadyPublished, "Publicado.", SummaryStatus.PUBLISHED, false);
        AppUser autoOff = person(7, SP, LocalTime.of(23, 0));
        autoOff.setAutoPublish(false);
        users.saveAndFlush(autoOff);

        JobResult result = job.runDue();

        verifyPublishedTo("p1/logs", 1);
        verify(github, times(1)).upsertFile(anyLong(), anyString(), any(), any());
        assertThat(summaryOf(due).getStatus()).isEqualTo(SummaryStatus.PUBLISHED);
        assertThat(result.published()).isEqualTo(1);
        assertThat(result.failed()).isZero();
        assertThat(early.getId()).isNotNull();
    }

    @Test
    void republishes_altered_summary_keeping_the_persons_text() {
        AppUser u = person(1, SP, LocalTime.of(23, 0));
        setSummary(u, "Texto que ela editou.", SummaryStatus.PUBLISHED, true);

        assertThat(job.runDue().published()).isEqualTo(1);

        ArgumentCaptor<PublicationDoc> doc = ArgumentCaptor.forClass(PublicationDoc.class);
        verify(github).upsertFile(anyLong(), anyString(), doc.capture(), any());
        assertThat(doc.getValue().content()).contains("Texto que ela editou.");
        verify(gemini, never()).gerarResumo(anyList());
        assertThat(summaryOf(u).isAlteredAfterPublish()).isFalse();
    }

    @Test
    void generates_ai_draft_when_missing() {
        AppUser u = person(1, SP, LocalTime.of(23, 0));

        job.runDue();

        assertThat(summaryOf(u).getText()).isEqualTo("Resumo da IA.");
        assertThat(summaryOf(u).getStatus()).isEqualTo(SummaryStatus.PUBLISHED);
    }

    @Test
    void generates_plain_draft_when_ai_fails() {
        AppUser u = person(1, SP, LocalTime.of(23, 0));
        when(gemini.gerarResumo(anyList())).thenThrow(new AiSummaryException("A IA devolveu uma resposta vazia."));

        JobResult result = job.runDue();

        assertThat(result.published()).isEqualTo(1);
        assertThat(summaryOf(u).getText()).isEqualTo("- estudei algo");
        assertThat(summaryOf(u).getStatus()).isEqualTo(SummaryStatus.PUBLISHED);
    }

    // Review Focus 2

    @Test
    void due_check_uses_user_zone() {
        person(1, SP, LocalTime.of(23, 0));                // 23:30 em Sao Paulo: na hora
        person(2, "Asia/Tokyo", LocalTime.of(23, 0));      // 11:30 em Toquio: ainda nao

        JobResult result = job.runDue();

        verifyPublishedTo("p1/logs", 1);
        verifyPublishedTo("p2/logs", 0);
        assertThat(result.published()).isEqualTo(1);
    }

    // Review Focus 3

    @Test
    void revoked_installation_is_marked_broken_and_others_continue() {
        AppUser revoked = person(1, SP, LocalTime.of(23, 0));
        AppUser ok = person(2, SP, LocalTime.of(23, 0));
        when(github.upsertFile(anyLong(), eq("p1/logs"), any(), any()))
                .thenThrow(new InstallationRevokedException("O Worklog perdeu o acesso ao seu repositório.", null));

        JobResult result = job.runDue();

        assertThat(installations.findByUserId(revoked.getId()).orElseThrow().getStatus()).isEqualTo(InstallationStatus.BROKEN);
        assertThat(entries.findByUserIdAndDayOrderByCreatedAtAscIdAsc(revoked.getId(), userClock.today(revoked))).hasSize(1);
        assertThat(summaryOf(ok).getStatus()).isEqualTo(SummaryStatus.PUBLISHED);
        assertThat(result.published()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(1);
    }

    @Test
    void github_error_for_one_user_does_not_stop_the_others() {
        AppUser failing = person(1, SP, LocalTime.of(23, 0));
        AppUser ok = person(2, SP, LocalTime.of(23, 0));
        when(github.upsertFile(anyLong(), eq("p1/logs"), any(), any())).thenThrow(new GitHubException("Falhou."));

        JobResult result = job.runDue();

        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.published()).isEqualTo(1);
        assertThat(summaryOf(ok).getStatus()).isEqualTo(SummaryStatus.PUBLISHED);
        assertThat(summaries.findByUserIdAndDay(failing.getId(), userClock.today(failing)))
                .map(DailySummary::getStatus).isNotEqualTo(java.util.Optional.of(SummaryStatus.PUBLISHED));
        assertThat(installations.findByUserId(failing.getId()).orElseThrow().getStatus()).isEqualTo(InstallationStatus.ACTIVE);
    }

    /**
     * Revisao final: um erro do GitHub desfazia o rascunho e a cota, e a execucao seguinte chamava o Gemini
     * de novo (ate ~24 vezes por dia, passando do limite de 3 que protege a cota gratuita compartilhada).
     */
    @Test
    void github_failure_keeps_the_ai_draft_and_quota_so_gemini_is_called_once() {
        AppUser u = person(1, SP, LocalTime.of(23, 0));
        when(github.upsertFile(anyLong(), anyString(), any(), any())).thenThrow(new GitHubException("Falhou."));

        job.runDue();
        job.runDue();

        verify(gemini, times(1)).gerarResumo(anyList());
        assertThat(summaryOf(u).getText()).isEqualTo("Resumo da IA.");
        assertThat(summaryOf(u).getStatus()).isEqualTo(SummaryStatus.DRAFT);
        assertThat(usage.findAll()).singleElement().extracting(com.worklog.worklog.summary.AiUsage::getCount).isEqualTo(1);
    }

    @Test
    void endpoint_returns_counts() throws Exception {
        person(1, SP, LocalTime.of(23, 0));
        person(2, SP, LocalTime.of(23, 45));

        mvc.perform(post("/internal/jobs/run").header("X-Job-Secret", "segredo-falso"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(1))
                .andExpect(jsonPath("$.skipped").value(1))
                .andExpect(jsonPath("$.failed").value(0));
    }
}
