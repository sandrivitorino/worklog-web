package com.worklog.worklog.summary;

import java.util.List;

/**
 * Resumo de hoje como a tela recebe. status: NONE (ainda nao existe), DRAFT, PUBLISHED ou FAILED;
 * altered = publicado e depois alterado (a tela mostra "Alterado").
 */
public record SummaryDto(String text, List<String> themes, String status, boolean altered,
                         int quotaUsed, int quotaMax, String commitSha) {

    static SummaryDto none(int quotaUsed) {
        return new SummaryDto(null, List.of(), "NONE", false, quotaUsed, SummaryService.AI_QUOTA_PER_DAY, null);
    }

    static SummaryDto of(DailySummary s, int quotaUsed) {
        return new SummaryDto(s.getText(), SummaryService.themesOf(s), s.getStatus().name(), s.isAlteredAfterPublish(),
                quotaUsed, SummaryService.AI_QUOTA_PER_DAY, s.getCommitSha());
    }
}
