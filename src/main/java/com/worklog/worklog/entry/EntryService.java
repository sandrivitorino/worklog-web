package com.worklog.worklog.entry;

import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.summary.SummaryService;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/** Registros do dia. Toda operacao recebe a pessoa logada e so enxerga os registros dela. */
@Service
public class EntryService {

    public static final int MAX_PER_DAY = 50;

    private final EntryRepository entries;
    private final UserClock userClock;
    private final Clock clock;
    private final SummaryService summaries;

    public EntryService(EntryRepository entries, UserClock userClock, Clock clock, SummaryService summaries) {
        this.entries = entries;
        this.userClock = userClock;
        this.clock = clock;
        this.summaries = summaries;
    }

    @Transactional
    public Entry add(AppUser u, String text) {
        String clean = validate(text);
        Instant now = clock.instant();
        // O dia e o do fuso da pessoa: 23:30 em Sao Paulo conta para hoje, mesmo ja sendo amanha em UTC.
        var day = userClock.dayOf(u, now);
        if (entries.countByUserIdAndDay(u.getId(), day) >= MAX_PER_DAY) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "ENTRY_LIMIT",
                    "Você chegou ao limite de " + MAX_PER_DAY + " registros por dia.");
        }
        Entry saved = entries.save(new Entry(u.getId(), clean, now, day));
        summaries.markAltered(u, day);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Entry> today(AppUser u) {
        return entries.findByUserIdAndDayOrderByCreatedAtAscIdAsc(u.getId(), userClock.today(u));
    }

    @Transactional
    public Entry edit(AppUser u, long id, String text) {
        String clean = validate(text);
        Entry entry = own(u, id);
        if (!clean.equals(entry.getText())) {
            entry.setText(clean);
            summaries.markAltered(u, entry.getDay());
        }
        return entry;
    }

    @Transactional
    public void delete(AppUser u, long id) {
        Entry entry = own(u, id);
        entries.delete(entry);
        summaries.markAltered(u, entry.getDay());
    }

    /** Registro de outra pessoa responde 404, igual a um id que nao existe: nao revela que ele existe. */
    private Entry own(AppUser u, long id) {
        return entries.findByIdAndUserId(id, u.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Registro não encontrado."));
    }

    private static String validate(String text) {
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty() || clean.length() > Entry.MAX_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ENTRY_INVALID",
                    "Escreva entre 1 e " + Entry.MAX_LENGTH + " caracteres.");
        }
        return clean;
    }
}
