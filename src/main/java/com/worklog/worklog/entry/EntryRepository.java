package com.worklog.worklog.entry;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Toda consulta recebe o userId: ninguem le registros de outra pessoa. */
public interface EntryRepository extends JpaRepository<Entry, Long> {

    List<Entry> findByUserIdAndDayOrderByCreatedAtAscIdAsc(Long userId, LocalDate day);

    long countByUserIdAndDay(Long userId, LocalDate day);

    Optional<Entry> findByIdAndUserId(Long id, Long userId);
}
