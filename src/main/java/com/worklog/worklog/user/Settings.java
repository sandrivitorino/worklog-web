package com.worklog.worklog.user;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalTime;

/** Preferencias da pessoa. publishTime vai e volta como "HH:mm" (ex.: "23:00"). */
public record Settings(String zone,
                       @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm") LocalTime publishTime,
                       boolean autoPublish,
                       boolean includeEntries) {
}
