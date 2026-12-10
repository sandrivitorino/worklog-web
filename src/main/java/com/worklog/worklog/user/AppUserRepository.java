package com.worklog.worklog.user;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByGithubId(long githubId);

    /**
     * SELECT ... FOR UPDATE SKIP LOCKED. Se outra execução do job já travou a pessoa, volta vazio em vez de
     * esperar. No Hibernate, timeout -2 é o pedido de SKIP LOCKED.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select u from AppUser u where u.id = :id")
    Optional<AppUser> lockById(@Param("id") long id);

    /** Quem tem envio automático ligado. Horário e fuso são conferidos depois, no fuso de cada pessoa. */
    @Query("select u.id from AppUser u where u.autoPublish = true and u.firstPublishConfirmed = true order by u.id")
    List<Long> findAutoPublishCandidates();
}
