package com.worklog.worklog.config;

import com.worklog.worklog.user.AppUser;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/** "Hoje" e "agora" no fuso da pessoa: 23:30 em São Paulo ainda é hoje, mesmo já sendo amanhã em UTC. */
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
