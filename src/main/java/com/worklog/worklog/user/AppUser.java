package com.worklog.worklog.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalTime;

/** Uma pessoa que entrou com GitHub. Nenhum token do GitHub fica guardado aqui. */
@Entity
@Table(name = "app_user")
public class AppUser {

    public static final String DEFAULT_ZONE = "America/Sao_Paulo";
    public static final LocalTime DEFAULT_PUBLISH_TIME = LocalTime.of(23, 0);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "github_id", nullable = false, unique = true)
    private long githubId;

    @Column(nullable = false, length = 100)
    private String login;

    @Column(name = "noreply_email", nullable = false, length = 200)
    private String noreplyEmail;

    @Column(nullable = false, length = 64)
    private String zone = DEFAULT_ZONE;

    @Column(name = "publish_time", nullable = false)
    private LocalTime publishTime = DEFAULT_PUBLISH_TIME;

    @Column(name = "auto_publish", nullable = false)
    private boolean autoPublish = true;

    @Column(name = "include_entries", nullable = false)
    private boolean includeEntries = false;

    @Column(name = "first_publish_confirmed", nullable = false)
    private boolean firstPublishConfirmed = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AppUser() {
    }

    public AppUser(long githubId, String login, String noreplyEmail) {
        this.githubId = githubId;
        this.login = login;
        this.noreplyEmail = noreplyEmail;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public long getGithubId() { return githubId; }
    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
    public String getNoreplyEmail() { return noreplyEmail; }
    public void setNoreplyEmail(String noreplyEmail) { this.noreplyEmail = noreplyEmail; }
    public String getZone() { return zone; }
    public void setZone(String zone) { this.zone = zone; }
    public LocalTime getPublishTime() { return publishTime; }
    public void setPublishTime(LocalTime publishTime) { this.publishTime = publishTime; }
    public boolean isAutoPublish() { return autoPublish; }
    public void setAutoPublish(boolean autoPublish) { this.autoPublish = autoPublish; }
    public boolean isIncludeEntries() { return includeEntries; }
    public void setIncludeEntries(boolean includeEntries) { this.includeEntries = includeEntries; }
    public boolean isFirstPublishConfirmed() { return firstPublishConfirmed; }
    public void setFirstPublishConfirmed(boolean firstPublishConfirmed) { this.firstPublishConfirmed = firstPublishConfirmed; }
    public Instant getCreatedAt() { return createdAt; }
}
