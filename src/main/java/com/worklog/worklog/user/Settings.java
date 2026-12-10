package com.worklog.worklog.user;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalTime;

/** Preferências da pessoa. publishTime trafega como "HH:mm". */
public record Settings(String zone,
                       @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm") LocalTime publishTime,
                       boolean autoPublish,
                       boolean includeEntries) {
}
