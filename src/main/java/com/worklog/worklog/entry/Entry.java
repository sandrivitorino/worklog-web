package com.worklog.worklog.entry;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

/** Um registro do dia ("hoje li sobre APIs REST"). O dia e calculado no fuso da pessoa ao salvar. */
@Entity
@Table(name = "entry")
public class Entry {

    public static final int MAX_LENGTH = 2000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = MAX_LENGTH)
    private String text;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "dia", nullable = false)
    private LocalDate day;

    protected Entry() {
    }

    public Entry(Long userId, String text, Instant createdAt, LocalDate day) {
        this.userId = userId;
        this.text = text;
        this.createdAt = createdAt;
        this.day = day;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public Instant getCreatedAt() { return createdAt; }
    public LocalDate getDay() { return day; }
}
