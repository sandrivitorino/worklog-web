package com.worklog.worklog.summary;

import com.worklog.worklog.security.CurrentUser;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/summary/today")
public class SummaryController {

    private final SummaryService summaries;
    private final CurrentUser currentUser;

    public SummaryController(SummaryService summaries, CurrentUser currentUser) {
        this.summaries = summaries;
        this.currentUser = currentUser;
    }

    @GetMapping
    public SummaryDto today() {
        AppUser u = currentUser.get();
        int quota = summaries.quotaUsed(u);
        return summaries.today(u).map(s -> SummaryDto.of(s, quota)).orElseGet(() -> SummaryDto.none(quota));
    }

    @PostMapping("/generate")
    public SummaryDto generate(@RequestParam(defaultValue = "ai") String mode) {
        if (!mode.equals("ai") && !mode.equals("plain")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Modo inválido: use ai ou plain.");
        }
        AppUser u = currentUser.get();
        DailySummary s = summaries.generate(u, mode.equals("plain"));
        return SummaryDto.of(s, summaries.quotaUsed(u));
    }

    @PutMapping
    public SummaryDto edit(@RequestBody TextBody body) {
        AppUser u = currentUser.get();
        DailySummary s = summaries.edit(u, body.text());
        return SummaryDto.of(s, summaries.quotaUsed(u));
    }

    /** confirmFirst: a pessoa viu a previa e confirmou a primeira publicacao (exigido so na primeira vez). */
    @PostMapping("/publish")
    public SummaryService.PublishOutcome publish(@RequestBody(required = false) PublishBody body) {
        return summaries.publish(currentUser.get(), body != null && body.confirmFirst());
    }

    public record TextBody(String text) {
    }

    public record PublishBody(boolean confirmFirst) {
    }
}
