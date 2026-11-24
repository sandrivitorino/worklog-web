package com.worklog.worklog.user;

import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.summary.SummaryService;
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
import java.time.LocalTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({SettingsService.class, UserClock.class, SettingsServiceTest.FixedClock.class})
class SettingsServiceTest {

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-11-24T21:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired
    SettingsService service;

    @Autowired
    AppUserRepository users;

    @MockitoBean
    SummaryService summaries;

    AppUser ana;

    @BeforeEach
    void setUp() {
        ana = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
    }

    private static void assertInvalid(Throwable e) {
        assertThat(e).isInstanceOf(ApiException.class);
        assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(((ApiException) e).getCode()).isEqualTo("SETTINGS_INVALID");
    }

    @Test
    void get_returns_defaults() {
        assertThat(service.get(ana)).isEqualTo(new Settings("America/Sao_Paulo", LocalTime.of(23, 0), true, false));
    }

    @Test
    void rejects_unknown_zone() {
        assertThatThrownBy(() -> service.update(ana, new Settings("Marte/Olympus", LocalTime.of(23, 0), true, false)))
                .satisfies(SettingsServiceTest::assertInvalid);
        assertThatThrownBy(() -> service.update(ana, new Settings(null, LocalTime.of(23, 0), true, false)))
                .satisfies(SettingsServiceTest::assertInvalid);
    }

    @Test
    void rejects_publish_time_not_on_quarter_hour() {
        assertThatThrownBy(() -> service.update(ana, new Settings("America/Sao_Paulo", LocalTime.of(22, 10), true, false)))
                .satisfies(SettingsServiceTest::assertInvalid);
        assertThatThrownBy(() -> service.update(ana, new Settings("America/Sao_Paulo", LocalTime.of(22, 15, 30), true, false)))
                .satisfies(SettingsServiceTest::assertInvalid);
        assertThatThrownBy(() -> service.update(ana, new Settings("America/Sao_Paulo", null, true, false)))
                .satisfies(SettingsServiceTest::assertInvalid);
    }

    /**
     * Revisao final + decisao da autora: depois das 23:00, um atraso do agendador do GitHub joga a execucao
     * para o dia seguinte e o dia anterior nunca seria publicado.
     */
    @Test
    void rejects_publish_time_after_23_00() {
        for (LocalTime late : new LocalTime[]{LocalTime.of(23, 15), LocalTime.of(23, 30), LocalTime.of(23, 45)}) {
            assertThatThrownBy(() -> service.update(ana, new Settings("America/Sao_Paulo", late, true, false)))
                    .satisfies(SettingsServiceTest::assertInvalid);
        }
    }

    @Test
    void accepts_23_00_and_persists_all_fields() {
        Settings novo = new Settings("Europe/Lisbon", LocalTime.of(23, 0), false, true);

        assertThat(service.update(ana, novo)).isEqualTo(novo);

        AppUser lido = users.findById(ana.getId()).orElseThrow();
        assertThat(lido.getZone()).isEqualTo("Europe/Lisbon");
        assertThat(lido.getPublishTime()).isEqualTo(LocalTime.of(23, 0));
        assertThat(lido.isAutoPublish()).isFalse();
        assertThat(lido.isIncludeEntries()).isTrue();
    }

    @Test
    void accepts_quarter_hours() {
        for (int minute : new int[]{0, 15, 30, 45}) {
            service.update(ana, new Settings("America/Sao_Paulo", LocalTime.of(21, minute), true, false));
        }
        assertThat(users.findById(ana.getId()).orElseThrow().getPublishTime()).isEqualTo(LocalTime.of(21, 45));
    }

    @Test
    void toggling_include_entries_marks_today_altered() {
        service.update(ana, new Settings("America/Sao_Paulo", LocalTime.of(23, 0), true, true));

        verify(summaries).markAltered(any(AppUser.class), org.mockito.ArgumentMatchers.eq(LocalDate.of(2026, 11, 24)));
    }

    @Test
    void other_changes_do_not_mark_altered() {
        service.update(ana, new Settings("America/Sao_Paulo", LocalTime.of(22, 0), false, false));

        verify(summaries, never()).markAltered(any(), any());
    }
}
