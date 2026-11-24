package com.worklog.worklog.summary;

import com.worklog.worklog.ai.AiSummary;
import com.worklog.worklog.ai.AiSummaryException;
import com.worklog.worklog.ai.GeminiService;
import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.entry.Entry;
import com.worklog.worklog.entry.EntryRepository;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Rascunho do resumo do dia. A IA e chamada so quando a pessoa pede (ou pelo job), com limite diario
 * porque a cota gratuita do Gemini e dividida entre todo mundo. Se a IA falhar, o rascunho anterior fica
 * como estava e a pessoa pode usar a lista simples dos registros.
 *
 * Le os registros direto do EntryRepository (e nao do EntryService) para nao criar dependencia circular:
 * o EntryService chama markAltered daqui.
 */
@Service
public class SummaryService {

    public static final int AI_QUOTA_PER_DAY = 3;
    public static final int MAX_TEXT = 10000;

    private final DailySummaryRepository summaries;
    private final AiUsageRepository usage;
    private final EntryRepository entries;
    private final GeminiService gemini;
    private final UserClock userClock;

    public SummaryService(DailySummaryRepository summaries, AiUsageRepository usage, EntryRepository entries,
                          GeminiService gemini, UserClock userClock) {
        this.summaries = summaries;
        this.usage = usage;
        this.entries = entries;
        this.gemini = gemini;
        this.userClock = userClock;
    }

    @Transactional
    public DailySummary generate(AppUser u, boolean plainList) {
        LocalDate day = userClock.today(u);
        List<String> texts = entries.findByUserIdAndDayOrderByCreatedAtAscIdAsc(u.getId(), day).stream()
                .map(Entry::getText).toList();
        if (texts.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "NO_ENTRIES", "Registre algo hoje antes de gerar o resumo.");
        }

        String text;
        List<String> themes;
        if (plainList) {
            text = String.join("\n", texts.stream().map(t -> "- " + t.replaceAll("\\s+", " ").strip()).toList());
            themes = List.of();
        } else {
            AiUsage today = usage.findById(new AiUsage.Key(u.getId(), day)).orElseGet(() -> new AiUsage(u.getId(), day));
            if (today.getCount() >= AI_QUOTA_PER_DAY) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI_QUOTA",
                        "Você já gerou " + AI_QUOTA_PER_DAY + " resumos com IA hoje. Use a lista simples ou edite o texto.");
            }
            AiSummary ai;
            try {
                ai = gemini.gerarResumo(texts);
            } catch (AiSummaryException e) {
                // Nada foi alterado: o rascunho anterior continua e a tentativa nao conta na cota.
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", e.getMessage());
            }
            today.increment();
            usage.save(today);
            text = ai.resumo();
            themes = ai.temas();
        }

        DailySummary summary = summaries.findByUserIdAndDay(u.getId(), day).orElseGet(() -> new DailySummary(u.getId(), day));
        summary.setText(text);
        summary.setThemes(joinThemes(themes));
        applyChange(summary);
        return summaries.save(summary);
    }

    @Transactional
    public DailySummary edit(AppUser u, String text) {
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty() || clean.length() > MAX_TEXT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SUMMARY_INVALID",
                    "O resumo precisa ter entre 1 e " + MAX_TEXT + " caracteres.");
        }
        LocalDate day = userClock.today(u);
        DailySummary summary = summaries.findByUserIdAndDay(u.getId(), day).orElseGet(() -> new DailySummary(u.getId(), day));
        if (clean.equals(summary.getText())) {
            return summary;
        }
        summary.setText(clean);
        applyChange(summary);
        return summaries.save(summary);
    }

    @Transactional(readOnly = true)
    public Optional<DailySummary> today(AppUser u) {
        return summaries.findByUserIdAndDay(u.getId(), userClock.today(u));
    }

    @Transactional(readOnly = true)
    public int quotaUsed(AppUser u) {
        return usage.findById(new AiUsage.Key(u.getId(), userClock.today(u))).map(AiUsage::getCount).orElse(0);
    }

    /** Algo do dia mudou depois de publicar: a tela mostra "Alterado" e o job publica de novo. */
    @Transactional
    public void markAltered(AppUser u, LocalDate day) {
        summaries.findByUserIdAndDay(u.getId(), day)
                .filter(s -> s.getStatus() == SummaryStatus.PUBLISHED)
                .ifPresent(s -> s.setAlteredAfterPublish(true));
    }

    public static List<String> themesOf(DailySummary s) {
        if (s.getThemes() == null || s.getThemes().isBlank()) {
            return List.of();
        }
        return Arrays.stream(s.getThemes().split(",")).map(String::strip).filter(t -> !t.isEmpty()).toList();
    }

    /** Publicado continua publicado, mas marcado como alterado; rascunho ou falha voltam a ser rascunho. */
    private static void applyChange(DailySummary summary) {
        if (summary.getStatus() == SummaryStatus.PUBLISHED) {
            summary.setAlteredAfterPublish(true);
        } else {
            summary.setStatus(SummaryStatus.DRAFT);
        }
    }

    /** Guardado como "a,b,c": virgula dentro de um tema vira espaco para nao partir o tema em dois. */
    private static String joinThemes(List<String> themes) {
        return String.join(",", themes.stream().map(t -> t.replace(',', ' ').replaceAll("\\s+", " ").strip())
                .filter(t -> !t.isEmpty()).toList());
    }
}
