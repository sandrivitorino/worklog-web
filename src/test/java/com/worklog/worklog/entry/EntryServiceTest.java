package com.worklog.worklog.entry;

import com.worklog.worklog.config.UserClock;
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

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({EntryService.class, UserClock.class, EntryServiceTest.FixedClock.class})
@org.springframework.test.context.bean.override.mockito.MockitoBean(types = com.worklog.worklog.summary.SummaryService.class)
class EntryServiceTest {

    /** 02:30 UTC do dia 25 = 23:30 do dia 24 em Sao Paulo. */
    static final Instant AGORA = Instant.parse("2026-11-25T02:30:00Z");

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(AGORA, ZoneOffset.UTC);
        }
    }

    @Autowired
    EntryService service;

    @Autowired
    EntryRepository entries;

    @Autowired
    AppUserRepository users;

    AppUser ana;
    AppUser bia;

    @BeforeEach
    void setUp() {
        ana = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
        bia = users.saveAndFlush(new AppUser(11L, "bia", "11+bia@users.noreply.github.com"));
    }

    private static void assertApiError(Throwable e, HttpStatus status, String code) {
        assertThat(e).isInstanceOf(ApiException.class);
        assertThat(((ApiException) e).getStatus()).isEqualTo(status);
        assertThat(((ApiException) e).getCode()).isEqualTo(code);
    }

    @Test
    void add_trims_text() {
        assertThat(service.add(ana, "  li sobre OAuth \n").getText()).isEqualTo("li sobre OAuth");
    }

    @Test
    void add_rejects_blank_and_2001_chars() {
        assertThatThrownBy(() -> service.add(ana, "   "))
                .satisfies(e -> assertApiError(e, HttpStatus.BAD_REQUEST, "ENTRY_INVALID"));
        assertThatThrownBy(() -> service.add(ana, null))
                .satisfies(e -> assertApiError(e, HttpStatus.BAD_REQUEST, "ENTRY_INVALID"));
        assertThatThrownBy(() -> service.add(ana, "x".repeat(2001)))
                .satisfies(e -> assertApiError(e, HttpStatus.BAD_REQUEST, "ENTRY_INVALID"));
        assertThat(entries.count()).isZero();
    }

    @Test
    void add_accepts_exactly_2000() {
        assertThat(service.add(ana, "x".repeat(2000)).getText()).hasSize(2000);
    }

    @Test
    void fifty_first_entry_is_rejected() {
        for (int i = 1; i <= 50; i++) {
            service.add(ana, "registro " + i);
        }

        assertThatThrownBy(() -> service.add(ana, "registro 51"))
                .satisfies(e -> assertApiError(e, HttpStatus.TOO_MANY_REQUESTS, "ENTRY_LIMIT"));
        assertThat(service.today(ana)).hasSize(50);
    }

    @Test
    void limit_is_per_user() {
        for (int i = 1; i <= 50; i++) {
            service.add(ana, "registro " + i);
        }

        assertThat(service.add(bia, "meu primeiro").getId()).isNotNull();
    }

    @Test
    void other_users_entry_is_404_on_edit_and_delete() {
        Entry daAna = service.add(ana, "da ana");

        assertThatThrownBy(() -> service.edit(bia, daAna.getId(), "invadido"))
                .satisfies(e -> assertApiError(e, HttpStatus.NOT_FOUND, "NOT_FOUND"));
        assertThatThrownBy(() -> service.delete(bia, daAna.getId()))
                .satisfies(e -> assertApiError(e, HttpStatus.NOT_FOUND, "NOT_FOUND"));
        assertThat(entries.findById(daAna.getId())).get().extracting(Entry::getText).isEqualTo("da ana");
    }

    @Test
    void edit_and_delete_own_entry() {
        Entry e = service.add(ana, "versao 1");

        assertThat(service.edit(ana, e.getId(), " versao 2 ").getText()).isEqualTo("versao 2");
        assertThatThrownBy(() -> service.edit(ana, e.getId(), ""))
                .satisfies(ex -> assertApiError(ex, HttpStatus.BAD_REQUEST, "ENTRY_INVALID"));

        service.delete(ana, e.getId());
        assertThat(service.today(ana)).isEmpty();
    }

    // Review Focus 2: virada do dia.

    @Test
    void entry_at_0230_utc_belongs_to_previous_local_day() {
        Entry e = service.add(ana, "estudei tarde da noite");

        assertThat(e.getDay()).isEqualTo(LocalDate.of(2026, 11, 24));
        assertThat(e.getCreatedAt()).isEqualTo(AGORA);
        assertThat(service.today(ana)).extracting(Entry::getId).containsExactly(e.getId());
    }

    @Test
    void same_instant_is_next_day_for_user_in_lisbon() {
        bia.setZone("Europe/Lisbon");
        users.saveAndFlush(bia);

        assertThat(service.add(bia, "manha em Lisboa").getDay()).isEqualTo(LocalDate.of(2026, 11, 25));
    }

    @Test
    void today_lists_only_own_entries_of_the_local_day_in_order() {
        entries.saveAndFlush(new Entry(ana.getId(), "ontem", Instant.parse("2026-11-24T02:00:00Z"), LocalDate.of(2026, 11, 23)));
        Entry b = entries.saveAndFlush(new Entry(ana.getId(), "b", Instant.parse("2026-11-24T20:00:00Z"), LocalDate.of(2026, 11, 24)));
        Entry a = entries.saveAndFlush(new Entry(ana.getId(), "a", Instant.parse("2026-11-24T10:00:00Z"), LocalDate.of(2026, 11, 24)));
        service.add(bia, "da bia");

        assertThat(service.today(ana)).extracting(Entry::getId).containsExactly(a.getId(), b.getId());
    }
}
