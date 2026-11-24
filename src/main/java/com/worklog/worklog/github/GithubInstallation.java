package com.worklog.worklog.github;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Instalacao do GitHub App de uma pessoa (uma por pessoa) e o repositorio escolhido para os logs. */
@Entity
@Table(name = "github_installation")
public class GithubInstallation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @Column(name = "installation_id", nullable = false)
    private long installationId;

    /** "dono/nome"; nulo ate a pessoa escolher. */
    @Column(name = "repo_full_name", length = 200)
    private String repoFullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InstallationStatus status = InstallationStatus.ACTIVE;

    protected GithubInstallation() {
    }

    public GithubInstallation(Long userId, long installationId) {
        this.userId = userId;
        this.installationId = installationId;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public long getInstallationId() { return installationId; }
    public void setInstallationId(long installationId) { this.installationId = installationId; }
    public String getRepoFullName() { return repoFullName; }
    public void setRepoFullName(String repoFullName) { this.repoFullName = repoFullName; }
    public InstallationStatus getStatus() { return status; }
    public void setStatus(InstallationStatus status) { this.status = status; }
}
