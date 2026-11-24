package com.worklog.worklog.github;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface GithubInstallationRepository extends JpaRepository<GithubInstallation, Long> {

    Optional<GithubInstallation> findByUserId(Long userId);
}
