package com.worklog.worklog.entry;

/** Registro como a tela recebe: horario "HH:mm" ja no fuso da pessoa. */
public record EntryDto(long id, String time, String text) {
}
