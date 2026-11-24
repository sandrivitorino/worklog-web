package com.worklog.worklog.summary;

import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.entry.Entry;
import com.worklog.worklog.entry.EntryRepository;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({HistoryService.class, UserClock.class, HistoryServiceTest.FixedClock.class})
class HistoryServiceTest {

    static final LocalDate HOJE = LocalDate.of(2026, 11, 24);

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-11-24T21:00:00Z"), ZoneOffset.UTC); // 18:00 em Sao Paulo
        }
    }

    @Autowired
    HistoryService history;

    @Autowired
    AppUserRepository users;

    @Autowired
    EntryRepository entries;

    @Autowired
    DailySummaryRepository summaries;

    AppUser ana;
    AppUser bia;

    @BeforeEach
    void setUp() {
        ana = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
        bia = users.saveAndFlush(new AppUser(11L, "bia", "11+bia@users.noreply.github.com"));
    }

    private void entry(AppUser u, LocalDate day, int n) {
        for (int i = 0; i < n; i++) {
            entries.save(new Entry(u.getId(), "r" + i, Instant.parse("2026-11-01T12:00:00Z"), day));
        }
    }

    private void published(AppUser u, LocalDate day) {
        DailySummary s = new DailySummary(u.getId(), day);
        s.setText("R.");
        s.setStatus(SummaryStatus.PUBLISHED);
        summaries.save(s);
    }

    @Test
    void returns_70_days_ending_today_with_counts_and_published_flags() {
        entry(ana, HOJE.minusDays(1), 3);
        published(ana, HOJE.minusDays(1));
        entry(ana, HOJE.minusDays(69), 1);
        entry(ana, HOJE.minusDays(70), 5);   // fora da janela
        entry(bia, HOJE, 9);                  // de outra pessoa

        HistoryService.History h = history.of(ana);

        assertThat(h.days()).hasSize(70);
        assertThat(h.days().get(0).day()).isEqualTo(HOJE.minusDays(69));
        assertThat(h.days().get(69).day()).isEqualTo(HOJE);
        assertThat(h.days().get(0).entries()).isEqualTo(1);
        assertThat(h.days().get(68).entries()).isEqualTo(3);
        assertThat(h.days().get(68).published()).isTrue();
        assertThat(h.days().get(69).entries()).isZero();
    }

    @Test
    void streak_counts_consecutive_published_days_up_to_yesterday_plus_today_if_published() {
        published(ana, HOJE.minusDays(1));
        published(ana, HOJE.minusDays(2));
        published(ana, HOJE.minusDays(4)); // buraco no dia -3

        assertThat(history.of(ana).streak()).isEqualTo(2);

        published(ana, HOJE);
        assertThat(history.of(ana).streak()).isEqualTo(3);
    }

    @Test
    void streak_is_zero_when_yesterday_was_not_published() {
        published(ana, HOJE.minusDays(2));

        assertThat(history.of(ana).streak()).isZero();
    }

    @Test
    void draft_days_do_not_count() {
        DailySummary s = new DailySummary(ana.getId(), HOJE.minusDays(1));
        s.setText("R.");
        summaries.save(s);

        assertThat(history.of(ana).streak()).isZero();
        assertThat(history.of(ana).days().get(68).published()).isFalse();
    }
}
