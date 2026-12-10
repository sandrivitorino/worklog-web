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

    /** SELECT ... FOR UPDATE: trava a linha até o fim da transação, para cada publicação gerar um commit só. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from DailySummary s where s.userId = :userId and s.day = :day")
    Optional<DailySummary> findByUserIdAndDayForUpdate(@Param("userId") long userId, @Param("day") LocalDate day);
}
