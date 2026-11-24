package com.worklog.worklog.config;

import com.worklog.worklog.user.AppUser;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class UserClockTest {

    // 02:30 UTC do dia 25 = 23:30 do dia 24 em Sao Paulo (UTC-3)
    private static final Instant INSTANTE = Instant.parse("2026-11-25T02:30:00Z");

    private final UserClock userClock = new UserClock(Clock.fixed(INSTANTE, ZoneOffset.UTC));

    private AppUser pessoaNoFuso(String zone) {
        AppUser u = new AppUser(1L, "ana", "1+ana@users.noreply.github.com");
        u.setZone(zone);
        return u;
    }

    @Test
    void dayOf_uses_user_zone() {
        assertThat(userClock.dayOf(pessoaNoFuso("America/Sao_Paulo"), INSTANTE)).isEqualTo(LocalDate.of(2026, 11, 24));
        assertThat(userClock.dayOf(pessoaNoFuso("Europe/Lisbon"), INSTANTE)).isEqualTo(LocalDate.of(2026, 11, 25));
    }

    @Test
    void today_and_localTime_use_user_zone() {
        AppUser sp = pessoaNoFuso("America/Sao_Paulo");
        assertThat(userClock.today(sp)).isEqualTo(LocalDate.of(2026, 11, 24));
        assertThat(userClock.localTime(sp)).isEqualTo(LocalTime.of(23, 30));
    }

    @Test
    void new_user_defaults_to_sao_paulo() {
        AppUser u = new AppUser(1L, "ana", "1+ana@users.noreply.github.com");
        assertThat(u.getZone()).isEqualTo("America/Sao_Paulo");
        assertThat(userClock.today(u)).isEqualTo(LocalDate.of(2026, 11, 24));
    }
}
