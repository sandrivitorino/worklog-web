package com.worklog.worklog.config;

import com.worklog.worklog.user.AppUser;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * "Hoje" e "agora" no fuso de cada pessoa. O servidor pensa em UTC; quem decide o dia e o fuso dela.
 * Ex.: 23:30 em Sao Paulo ja e 02:30 do dia seguinte em UTC, mas o registro conta para o dia de Sao Paulo.
 */
@Component
public class UserClock {

    private final Clock clock;

    public UserClock(Clock clock) {
        this.clock = clock;
    }

    public LocalDate today(AppUser user) {
        return dayOf(user, clock.instant());
    }

    public LocalTime localTime(AppUser user) {
        return clock.instant().atZone(zoneOf(user)).toLocalTime();
    }

    public LocalDate dayOf(AppUser user, Instant instant) {
        return instant.atZone(zoneOf(user)).toLocalDate();
    }

    private static ZoneId zoneOf(AppUser user) {
        return ZoneId.of(user.getZone());
    }
}
