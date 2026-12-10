package com.worklog.worklog.summary;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;

/** Quantos resumos com IA a pessoa gerou num dia, para o limite diário. */
@Entity
@Table(name = "ai_usage")
public class AiUsage {

    @EmbeddedId
    private Key id;

    @Column(nullable = false)
    private int count;

    protected AiUsage() {
    }

    public AiUsage(Long userId, LocalDate day) {
        this.id = new Key(userId, day);
    }

    public Key getId() { return id; }
    public int getCount() { return count; }
    public void increment() { count++; }

    @Embeddable
    public static class Key implements Serializable {

        @Column(name = "user_id", nullable = false)
        private Long userId;

        @Column(name = "dia", nullable = false)
        private LocalDate day;

        protected Key() {
        }

        public Key(Long userId, LocalDate day) {
            this.userId = userId;
            this.day = day;
        }

        public Long getUserId() { return userId; }
        public LocalDate getDay() { return day; }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(userId, k.userId) && Objects.equals(day, k.day);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, day);
        }
    }
}
