package com.worklog.worklog.job;

import com.worklog.worklog.ai.GeminiService;
import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.entry.Entry;
import com.worklog.worklog.entry.EntryRepository;
import com.worklog.worklog.github.GitHubAppClient;
import com.worklog.worklog.github.GithubInstallation;
import com.worklog.worklog.github.GithubInstallationRepository;
import com.worklog.worklog.github.InstallationStatus;
import com.worklog.worklog.summary.AiUsageRepository;
import com.worklog.worklog.summary.DailySummary;
import com.worklog.worklog.summary.DailySummaryRepository;
import com.worklog.worklog.summary.SummaryStatus;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;

/**
 * Base dos testes do job: relogio fixo e dados gravados de verdade (sem @Transactional), porque o job
 * abre as proprias transacoes. Tudo e apagado depois de cada teste.
 */
abstract class JobTestSupport {

    /** 02:30 UTC do dia 25 = 23:30 do dia 24 em Sao Paulo = 11:30 do dia 25 em Toquio. */
    static final Instant AGORA = Instant.parse("2026-11-25T02:30:00Z");

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(AGORA, ZoneOffset.UTC);
        }
    }

    @Autowired
    AppUserRepository users;

    @Autowired
    GithubInstallationRepository installations;

    @Autowired
    EntryRepository entries;

    @Autowired
    DailySummaryRepository summaries;

    @Autowired
    AiUsageRepository usage;

    @Autowired
    UserClock userClock;

    @MockitoBean
    GitHubAppClient github;

    @MockitoBean
    GeminiService gemini;

    @AfterEach
    void cleanUp() {
        usage.deleteAll();
        summaries.deleteAll();
        installations.deleteAll();
        entries.deleteAll();
        users.deleteAll();
    }

    /** Pessoa pronta para o envio automatico; os testes mudam so o que interessa. */
    AppUser person(long githubId, String zone, LocalTime publishTime) {
        AppUser u = new AppUser(githubId, "p" + githubId, githubId + "+p" + githubId + "@users.noreply.github.com");
        u.setZone(zone);
        u.setPublishTime(publishTime);
        u.setFirstPublishConfirmed(true);
        u = users.saveAndFlush(u);
        GithubInstallation i = new GithubInstallation(u.getId(), 1000 + githubId);
        i.setRepoFullName("p" + githubId + "/logs");
        installations.saveAndFlush(i);
        entries.saveAndFlush(new Entry(u.getId(), "estudei algo", AGORA, userClock.today(u)));
        return u;
    }

    void setInstallation(AppUser u, InstallationStatus status) {
        GithubInstallation i = installations.findByUserId(u.getId()).orElseThrow();
        i.setStatus(status);
        installations.saveAndFlush(i);
    }

    void setSummary(AppUser u, String text, SummaryStatus status, boolean altered) {
        DailySummary s = summaries.findByUserIdAndDay(u.getId(), userClock.today(u))
                .orElseGet(() -> new DailySummary(u.getId(), userClock.today(u)));
        s.setText(text);
        s.setStatus(status);
        s.setAlteredAfterPublish(altered);
        if (status == SummaryStatus.PUBLISHED) {
            s.setCommitSha("antigo");
        }
        summaries.saveAndFlush(s);
    }
}
