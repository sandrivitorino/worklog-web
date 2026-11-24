package com.worklog.worklog.summary;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface DailySummaryRepository extends JpaRepository<DailySummary, Long> {

    Optional<DailySummary> findByUserIdAndDay(Long userId, LocalDate day);

    /**
     * Le o resumo com SELECT ... FOR UPDATE: a linha fica travada ate o fim da transacao, e quem tentar
     * ler do mesmo jeito espera. Usado para publicar (clique duplo e job nunca fazem dois commits).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from DailySummary s where s.userId = :userId and s.day = :day")
    Optional<DailySummary> findByUserIdAndDayForUpdate(@Param("userId") long userId, @Param("day") LocalDate day);
}
