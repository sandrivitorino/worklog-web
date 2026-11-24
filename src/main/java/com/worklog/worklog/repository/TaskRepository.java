package com.worklog.worklog.repository;

import com.worklog.worklog.entity.Task;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface TaskRepository extends JpaRepository<Task, Long> {

    // Sem ORDER BY o banco pode devolver as tasks em qualquer ordem.
    List<Task> findByDataGreaterThanEqualAndDataLessThanOrderByDataAscIdAsc(LocalDateTime inicio, LocalDateTime fim);

    List<Task> findAllByOrderByDataAscIdAsc();
}
