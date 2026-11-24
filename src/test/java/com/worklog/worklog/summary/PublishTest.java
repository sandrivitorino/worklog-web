package com.worklog.worklog.summary;

import com.worklog.worklog.ai.GeminiService;
import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.entry.EntryService;
import com.worklog.worklog.github.CommitAuthor;
import com.worklog.worklog.github.GitHubAppClient;
import com.worklog.worklog.github.GitHubException;
import com.worklog.worklog.github.GithubInstallation;
import com.worklog.worklog.github.GithubInstallationRepository;
import com.worklog.worklog.github.InstallationRevokedException;
import com.worklog.worklog.github.InstallationStatus;
import com.worklog.worklog.github.PublicationDoc;
import com.worklog.worklog.github.PublishResult;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import com.worklog.worklog.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PublishTest {

    @Autowired
    SummaryService service;

    @Autowired
    EntryService entryService;

    @Autowired
    GithubInstallationRepository installations;

    @Autowired
    AppUserRepository users;

    @Autowired
    UserClock userClock;

    @MockitoBean
    GitHubAppClient github;

    @MockitoBean
    GeminiService gemini;

    AppUser ana;

    @BeforeEach
    void setUp() {
        ana = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
        GithubInstallation i = new GithubInstallation(ana.getId(), 42L);
        i.setRepoFullName("ana/logs");
        installations.saveAndFlush(i);
        when(github.upsertFile(anyLong(), anyString(), any(), any())).thenReturn(new PublishResult("c1"));
    }

    private static void assertApiError(Throwable e, HttpStatus status, String code) {
        assertThat(e).isInstanceOf(ApiException.class);
        assertThat(((ApiException) e).getStatus()).isEqualTo(status);
        assertThat(((ApiException) e).getCode()).isEqualTo(code);
    }

    private void draft(String text) {
        entryService.add(ana, "li sobre OAuth");
        service.edit(ana, text);
    }

    private AppUser reloaded() {
        return users.findById(ana.getId()).orElseThrow();
    }

    private PublicationDoc sentDoc() {
        ArgumentCaptor<PublicationDoc> doc = ArgumentCaptor.forClass(PublicationDoc.class);
        verify(github).upsertFile(anyLong(), anyString(), doc.capture(), any());
        return doc.getValue();
    }

    @Test
    void no_summary_is_409() {
        assertThatThrownBy(() -> service.publish(ana, true))
                .satisfies(e -> assertApiError(e, HttpStatus.CONFLICT, "NO_SUMMARY"));
    }

    @Test
    void first_publish_requires_confirmation_and_sets_flag_after_success() {
        draft("Hoje estudei OAuth.");

        assertThatThrownBy(() -> service.publish(ana, false))
                .satisfies(e -> assertApiError(e, HttpStatus.CONFLICT, "FIRST_PUBLISH_CONFIRMATION_REQUIRED"));
        verify(github, never()).upsertFile(anyLong(), anyString(), any(), any());

        service.publish(ana, true);
        assertThat(reloaded().isFirstPublishConfirmed()).isTrue();

        service.edit(ana, "Texto novo.");
        service.publish(reloaded(), false); // depois da primeira, nao pede mais
        verify(github, times(2)).upsertFile(anyLong(), anyString(), any(), any());
    }

    @Test
    void failed_first_publish_does_not_set_the_flag() {
        draft("Hoje estudei OAuth.");
        when(github.upsertFile(anyLong(), anyString(), any(), any())).thenThrow(new GitHubException("Não consegui publicar."));

        assertThatThrownBy(() -> service.publish(ana, true)).isInstanceOf(GitHubException.class);

        assertThat(reloaded().isFirstPublishConfirmed()).isFalse();
        assertThat(service.today(ana).orElseThrow().getStatus()).isEqualTo(SummaryStatus.DRAFT);
    }

    @Test
    void publish_sends_doc_with_author_noreply_email_and_entries_only_if_included() {
        draft("Hoje estudei OAuth.");

        service.publish(ana, true);

        ArgumentCaptor<CommitAuthor> author = ArgumentCaptor.forClass(CommitAuthor.class);
        verify(github).upsertFile(eq(42L), eq("ana/logs"), any(), author.capture());
        assertThat(author.getValue()).isEqualTo(new CommitAuthor("ana", "10+ana@users.noreply.github.com"));
        PublicationDoc doc = sentDoc();
        assertThat(doc.path()).isEqualTo("logs/" + DateTimeFormatter.ofPattern("yyyy/MM/yyyy-MM-dd").format(userClock.today(ana)) + ".md");
        assertThat(doc.content()).contains("Hoje estudei OAuth.").doesNotContain("<details>").doesNotContain("li sobre OAuth");
    }

    @Test
    void entries_block_is_sent_when_person_turned_it_on() {
        ana.setIncludeEntries(true);
        ana = users.saveAndFlush(ana);
        draft("Hoje estudei OAuth.");

        service.publish(ana, true);

        assertThat(sentDoc().content()).contains("<details>").contains("li sobre OAuth");
    }

    @Test
    void success_sets_status_published_sha_time_and_clears_altered() {
        draft("Hoje estudei OAuth.");

        SummaryService.PublishOutcome outcome = service.publish(ana, true);

        assertThat(outcome).isEqualTo(new SummaryService.PublishOutcome("c1", false));
        DailySummary s = service.today(ana).orElseThrow();
        assertThat(s.getStatus()).isEqualTo(SummaryStatus.PUBLISHED);
        assertThat(s.getCommitSha()).isEqualTo("c1");
        assertThat(s.getPublishedAt()).isNotNull();
        assertThat(s.isAlteredAfterPublish()).isFalse();
    }

    @Test
    void publishing_again_without_changes_is_up_to_date_and_makes_no_commit() {
        draft("Hoje estudei OAuth.");
        service.publish(ana, true);

        SummaryService.PublishOutcome again = service.publish(reloaded(), false);

        assertThat(again).isEqualTo(new SummaryService.PublishOutcome("c1", true));
        verify(github, times(1)).upsertFile(anyLong(), anyString(), any(), any());
    }

    @Test
    void no_repo_is_409_no_installation() {
        draft("Hoje estudei OAuth.");
        GithubInstallation i = installations.findByUserId(ana.getId()).orElseThrow();
        i.setRepoFullName(null);
        installations.saveAndFlush(i);

        assertThatThrownBy(() -> service.publish(ana, true))
                .satisfies(e -> assertApiError(e, HttpStatus.CONFLICT, "NO_INSTALLATION"));
    }

    // Review Focus 3

    @Test
    void revoked_installation_marks_broken_and_keeps_draft() {
        draft("Hoje estudei OAuth.");
        when(github.upsertFile(anyLong(), anyString(), any(), any()))
                .thenThrow(new InstallationRevokedException("O Worklog perdeu o acesso ao seu repositório.", null));

        assertThatThrownBy(() -> service.publish(ana, true)).isInstanceOf(InstallationRevokedException.class);

        assertThat(installations.findByUserId(ana.getId()).orElseThrow().getStatus()).isEqualTo(InstallationStatus.BROKEN);
        DailySummary s = service.today(ana).orElseThrow();
        assertThat(s.getStatus()).isEqualTo(SummaryStatus.DRAFT);
        assertThat(s.getText()).isEqualTo("Hoje estudei OAuth.");
        assertThat(entryService.today(ana)).hasSize(1);
    }

    /** Revisao final: o repositorio sumiu; a pessoa precisa escolher outro (estado NO_REPO), nada e perdido. */
    @Test
    void missing_repository_clears_the_choice_and_keeps_the_draft() {
        draft("Hoje estudei OAuth.");
        when(github.upsertFile(anyLong(), anyString(), any(), any()))
                .thenThrow(new com.worklog.worklog.github.RepoUnavailableException("ana/logs", null));

        assertThatThrownBy(() -> service.publish(ana, true))
                .isInstanceOf(com.worklog.worklog.github.RepoUnavailableException.class);

        GithubInstallation i = installations.findByUserId(ana.getId()).orElseThrow();
        assertThat(i.getRepoFullName()).isNull();
        assertThat(i.getStatus()).isEqualTo(InstallationStatus.ACTIVE);
        DailySummary s = service.today(ana).orElseThrow();
        assertThat(s.getStatus()).isEqualTo(SummaryStatus.DRAFT);
        assertThat(s.getText()).isEqualTo("Hoje estudei OAuth.");
        assertThat(reloaded().isFirstPublishConfirmed()).isFalse();
    }

    @Test
    void broken_installation_is_409_installation_broken_without_calling_github() {
        draft("Hoje estudei OAuth.");
        GithubInstallation i = installations.findByUserId(ana.getId()).orElseThrow();
        i.setStatus(InstallationStatus.BROKEN);
        installations.saveAndFlush(i);

        assertThatThrownBy(() -> service.publish(ana, true))
                .satisfies(e -> assertApiError(e, HttpStatus.CONFLICT, "INSTALLATION_BROKEN"));
        verify(github, never()).upsertFile(anyLong(), anyString(), any(), any());
    }

    // Review Focus 4

    @Test
    void republish_after_edit_calls_upsert_again_with_new_text() {
        draft("Primeira versão.");
        service.publish(ana, true);
        service.edit(ana, "Segunda versão.");
        assertThat(service.today(ana).orElseThrow().isAlteredAfterPublish()).isTrue();
        when(github.upsertFile(anyLong(), anyString(), any(), any())).thenReturn(new PublishResult("c2"));

        SummaryService.PublishOutcome outcome = service.publish(reloaded(), false);

        assertThat(outcome).isEqualTo(new SummaryService.PublishOutcome("c2", false));
        ArgumentCaptor<PublicationDoc> docs = ArgumentCaptor.forClass(PublicationDoc.class);
        verify(github, times(2)).upsertFile(anyLong(), anyString(), docs.capture(), any());
        assertThat(docs.getAllValues().get(1).content()).contains("Segunda versão.").doesNotContain("Primeira versão.");
        assertThat(service.today(ana).orElseThrow().isAlteredAfterPublish()).isFalse();
    }
}
