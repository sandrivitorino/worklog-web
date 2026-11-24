package com.worklog.worklog.summary;

import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.user.AppUser;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Historico das ultimas 10 semanas para o mapa da tela: quantos registros houve em cada dia e se o resumo
 * daquele dia foi publicado. A sequencia ("N dias seguidos") conta dias publicados sem interrupcao
 * ate ontem, mais hoje se hoje ja foi publicado (o dia de hoje ainda nao "quebrou" a sequencia).
 */
@Service
public class HistoryService {

    public static final int DAYS = 70;

    private final EntityManager em;
    private final UserClock userClock;

    public HistoryService(EntityManager em, UserClock userClock) {
        this.em = em;
        this.userClock = userClock;
    }

    public record Day(LocalDate day, int entries, boolean published) {
    }

    public record History(List<Day> days, int streak) {
    }

    @Transactional(readOnly = true)
    public History of(AppUser u) {
        LocalDate today = userClock.today(u);
        LocalDate from = today.minusDays(DAYS - 1);

        Map<LocalDate, Integer> counts = new HashMap<>();
        em.createQuery("select e.day, count(e) from Entry e where e.userId = :u and e.day between :from and :to group by e.day",
                        Object[].class)
                .setParameter("u", u.getId()).setParameter("from", from).setParameter("to", today)
                .getResultList()
                .forEach(row -> counts.put((LocalDate) row[0], ((Number) row[1]).intValue()));

        Set<LocalDate> published = new HashSet<>(em.createQuery(
                        "select s.day from DailySummary s where s.userId = :u and s.status = :st and s.day between :from and :to",
                        LocalDate.class)
                .setParameter("u", u.getId()).setParameter("st", SummaryStatus.PUBLISHED)
                .setParameter("from", from).setParameter("to", today)
                .getResultList());

        List<Day> days = new ArrayList<>(DAYS);
        for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
            days.add(new Day(d, counts.getOrDefault(d, 0), published.contains(d)));
        }

        int streak = 0;
        for (LocalDate d = today.minusDays(1); !d.isBefore(from) && published.contains(d); d = d.minusDays(1)) {
            streak++;
        }
        if (published.contains(today)) {
            streak++;
        }
        return new History(days, streak);
    }
}
