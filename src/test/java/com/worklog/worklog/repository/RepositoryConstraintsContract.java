package com.worklog.worklog.repository;

import com.worklog.worklog.summary.DailySummary;
import com.worklog.worklog.summary.DailySummaryRepository;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Casos que dependem das restrições do banco (e não do código Java).
 * Rodam no Postgres real (RepositoryConstraintsTest, com Docker) e no H2 (RepositoryConstraintsH2Test).
 */
@Transactional // os testes moram aqui; sem isto o Spring não abre a transação de teste (que faz rollback no fim)
abstract class RepositoryConstraintsContract {

    private static final LocalDate DIA = LocalDate.of(2026, 11, 24);

    @Autowired
    AppUserRepository users;

    @Autowired
    DailySummaryRepository summaries;

    @Test
    void second_summary_same_user_day_is_rejected() {
        AppUser u = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
        summaries.saveAndFlush(new DailySummary(u.getId(), DIA));

        assertThatThrownBy(() -> summaries.saveAndFlush(new DailySummary(u.getId(), DIA)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void same_day_for_another_user_is_accepted() {
        AppUser a = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
        AppUser b = users.saveAndFlush(new AppUser(11L, "bia", "11+bia@users.noreply.github.com"));
        summaries.saveAndFlush(new DailySummary(a.getId(), DIA));
        summaries.saveAndFlush(new DailySummary(b.getId(), DIA));

        assertThat(summaries.count()).isEqualTo(2);
    }

    @Test
    void duplicate_github_id_is_rejected() {
        users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));

        assertThatThrownBy(() -> users.saveAndFlush(new AppUser(10L, "ana-novo", "10+ana-novo@users.noreply.github.com")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void new_user_gets_default_settings() {
        AppUser u = users.saveAndFlush(new AppUser(10L, "ana", "10+ana@users.noreply.github.com"));
        AppUser lido = users.findById(u.getId()).orElseThrow();

        assertThat(lido.getZone()).isEqualTo("America/Sao_Paulo");
        assertThat(lido.getPublishTime()).isEqualTo(java.time.LocalTime.of(23, 0));
        assertThat(lido.isAutoPublish()).isTrue();
        assertThat(lido.isIncludeEntries()).isFalse();
        assertThat(lido.isFirstPublishConfirmed()).isFalse();
        assertThat(lido.getCreatedAt()).isNotNull();
    }
}
