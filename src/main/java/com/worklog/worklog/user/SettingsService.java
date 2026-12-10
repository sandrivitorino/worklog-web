package com.worklog.worklog.user;

import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.summary.SummaryService;
import com.worklog.worklog.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.ZoneId;

@Service
public class SettingsService {

    public static final LocalTime LATEST_PUBLISH_TIME = LocalTime.of(23, 0);

    private final AppUserRepository users;
    private final SummaryService summaries;
    private final UserClock userClock;

    public SettingsService(AppUserRepository users, SummaryService summaries, UserClock userClock) {
        this.users = users;
        this.summaries = summaries;
        this.userClock = userClock;
    }

    public Settings get(AppUser u) {
        return new Settings(u.getZone(), u.getPublishTime(), u.isAutoPublish(), u.isIncludeEntries());
    }

    @Transactional
    public Settings update(AppUser u, Settings s) {
        validate(s);
        AppUser user = users.findById(u.getId()).orElseThrow();
        boolean includeChanged = user.isIncludeEntries() != s.includeEntries();
        user.setZone(s.zone());
        user.setPublishTime(s.publishTime());
        user.setAutoPublish(s.autoPublish());
        user.setIncludeEntries(s.includeEntries());
        if (includeChanged) {
            // O arquivo de hoje muda com essa opção, então precisa ser publicado de novo.
            summaries.markAltered(user, userClock.today(user));
        }
        return get(user);
    }

    /** Horários de 15 em 15 minutos, no ritmo do agendador externo, e no máximo até 23:00. */
    private static void validate(Settings s) {
        if (s == null || s.zone() == null || s.publishTime() == null) {
            throw invalid("Preencha o fuso e o horário de publicação.");
        }
        try {
            ZoneId.of(s.zone());
        } catch (DateTimeException e) {
            throw invalid("Fuso horário desconhecido.");
        }
        LocalTime t = s.publishTime();
        if (t.getMinute() % 15 != 0 || t.getSecond() != 0 || t.getNano() != 0) {
            throw invalid("Escolha um horário em intervalos de 15 minutos (ex.: 22:00, 22:15).");
        }
        // Um atraso do agendador perto da meia-noite faria o dia virar antes da publicação.
        if (t.isAfter(LATEST_PUBLISH_TIME)) {
            throw invalid("Escolha um horário até 23:00, para dar tempo de publicar antes da meia-noite.");
        }
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "SETTINGS_INVALID", message);
    }
}
