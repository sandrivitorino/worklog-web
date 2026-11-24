package com.worklog.worklog.summary;

import com.worklog.worklog.ai.GeminiService;
import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.entry.EntryRepository;
import com.worklog.worklog.github.GitHubAppClient;
import com.worklog.worklog.github.GithubInstallation;
import com.worklog.worklog.github.GithubInstallationRepository;
import com.worklog.worklog.github.PublishResult;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Review Focus 6: clique duplo em "Publicar" (ou o job e a pessoa ao mesmo tempo) gera um unico commit.
 * Sem @Transactional no teste: cada thread precisa ver o que a outra gravou. Roda no H2 e no Postgres.
 */
abstract class PublishConcurrencyContract {

    @Autowired
    SummaryService service;

    @Autowired
    DailySummaryRepository summaries;

    @Autowired
    GithubInstallationRepository installations;

    @Autowired
    EntryRepository entries;

    @Autowired
    AppUserRepository users;

    @Autowired
    UserClock userClock;

    @MockitoBean
    GitHubAppClient github;

    @MockitoBean
    GeminiService gemini;

    @AfterEach
    void cleanUp() {
        summaries.deleteAll();
        installations.deleteAll();
        entries.deleteAll();
        users.deleteAll();
    }

    @Test
    void two_concurrent_publishes_make_one_commit() throws Exception {
        AppUser ana = new AppUser(10L, "ana", "10+ana@users.noreply.github.com");
        ana.setFirstPublishConfirmed(true);
        AppUser saved = users.saveAndFlush(ana);
        GithubInstallation i = new GithubInstallation(saved.getId(), 42L);
        i.setRepoFullName("ana/logs");
        installations.saveAndFlush(i);
        DailySummary s = new DailySummary(saved.getId(), userClock.today(saved));
        s.setText("Hoje estudei OAuth.");
        summaries.saveAndFlush(s);

        // O GitHub "demora": a segunda chamada chega enquanto a primeira ainda segura a trava.
        when(github.upsertFile(anyLong(), anyString(), any(), any())).thenAnswer(inv -> {
            Thread.sleep(400);
            return new PublishResult("c1");
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<SummaryService.PublishOutcome>> calls = List.of(
                    pool.submit(() -> { start.await(); return service.publish(saved, false); }),
                    pool.submit(() -> { start.await(); return service.publish(saved, false); }));
            start.countDown();
            List<SummaryService.PublishOutcome> outcomes = List.of(
                    calls.get(0).get(20, TimeUnit.SECONDS), calls.get(1).get(20, TimeUnit.SECONDS));

            verify(github, times(1)).upsertFile(anyLong(), anyString(), any(), any());
            assertThat(outcomes).extracting(SummaryService.PublishOutcome::alreadyUpToDate)
                    .containsExactlyInAnyOrder(false, true);
            assertThat(outcomes).extracting(SummaryService.PublishOutcome::commitSha).containsOnly("c1");
        } finally {
            pool.shutdownNow();
        }
    }
}
