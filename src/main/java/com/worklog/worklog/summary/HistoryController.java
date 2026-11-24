package com.worklog.worklog.summary;

import com.worklog.worklog.security.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HistoryController {

    private final HistoryService history;
    private final CurrentUser currentUser;

    public HistoryController(HistoryService history, CurrentUser currentUser) {
        this.history = history;
        this.currentUser = currentUser;
    }

    @GetMapping("/api/history")
    public HistoryService.History history() {
        return history.of(currentUser.get());
    }
}
