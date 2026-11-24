package com.worklog.worklog.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
public class Task {

    public static final int TAMANHO_MAXIMO = 2000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // O padrao seria VARCHAR(255): uma descricao maior que isso dava erro ao salvar.
    @Column(nullable = false, length = TAMANHO_MAXIMO)
    private String descricao;

    @Column(nullable = false)
    private LocalDateTime data;

    protected Task() {
    }

    public Task(String descricao, LocalDateTime data) {
        this.descricao = descricao;
        this.data = data;
    }

    public Long getId() {
        return id;
    }

    public String getDescricao() {
        return descricao;
    }

    public void setDescricao(String descricao) {
        this.descricao = descricao;
    }

    public LocalDateTime getData() {
        return data;
    }
}
