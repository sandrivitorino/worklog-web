package com.worklog.worklog.summary;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.time.LocalDate;

/** Resumo de um dia. O banco garante no máximo um por pessoa e dia. */
@Entity
@Table(name = "daily_summary",
        uniqueConstraints = @UniqueConstraint(name = "uk_daily_summary_user_dia", columnNames = {"user_id", "dia"}))
public class DailySummary {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "dia", nullable = false)
    private LocalDate day;

    /** Cabe a lista simples do maior dia permitido (migration V2). */
    @Column(length = SummaryService.MAX_TEXT)
    private String text;

    /** Temas separados por vírgula ("oauth,github-apps"). */
    @Column(length = 500)
    private String themes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SummaryStatus status = SummaryStatus.DRAFT;

    @Column(name = "altered_after_publish", nullable = false)
    private boolean alteredAfterPublish;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "commit_sha", length = 64)
    private String commitSha;

    protected DailySummary() {
    }

    public DailySummary(Long userId, LocalDate day) {
        this.userId = userId;
        this.day = day;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public LocalDate getDay() { return day; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public String getThemes() { return themes; }
    public void setThemes(String themes) { this.themes = themes; }
    public SummaryStatus getStatus() { return status; }
    public void setStatus(SummaryStatus status) { this.status = status; }
    public boolean isAlteredAfterPublish() { return alteredAfterPublish; }
    public void setAlteredAfterPublish(boolean alteredAfterPublish) { this.alteredAfterPublish = alteredAfterPublish; }
    public Instant getPublishedAt() { return publishedAt; }
    public void setPublishedAt(Instant publishedAt) { this.publishedAt = publishedAt; }
    public String getCommitSha() { return commitSha; }
    public void setCommitSha(String commitSha) { this.commitSha = commitSha; }
}
