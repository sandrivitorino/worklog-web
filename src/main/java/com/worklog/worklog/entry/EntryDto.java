package com.worklog.worklog.entry;

/** Registro como a tela recebe, com o horário "HH:mm" no fuso da pessoa. */
public record EntryDto(long id, String time, String text) {
}
