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
            // O arquivo publicado hoje passa a ter (ou deixar de ter) os registros: precisa publicar de novo.
            summaries.markAltered(user, userClock.today(user));
        }
        return get(user);
    }

    /**
     * Horario so em multiplos de 15 minutos, porque o agendador roda a cada 15 minutos:
     * um horario como 22:10 seria publicado de verdade as 22:15, o que confunde.
     */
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
            throw invalid("Escolha um horário em intervalos de 15 minutos (ex.: 23:00, 23:15).");
        }
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "SETTINGS_INVALID", message);
    }
}
