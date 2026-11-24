package com.worklog.worklog.summary;

import com.worklog.worklog.ai.AiSummary;
import com.worklog.worklog.ai.AiSummaryException;
import com.worklog.worklog.ai.GeminiService;
import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.entry.Entry;
import com.worklog.worklog.entry.EntryRepository;
import com.worklog.worklog.github.CommitAuthor;
import com.worklog.worklog.github.EntryLine;
import com.worklog.worklog.github.GitHubAppClient;
import com.worklog.worklog.github.GitHubException;
import com.worklog.worklog.github.GithubInstallation;
import com.worklog.worklog.github.InstallationRevokedException;
import com.worklog.worklog.github.InstallationService;
import com.worklog.worklog.github.InstallationStatus;
import com.worklog.worklog.github.PublicationDoc;
import com.worklog.worklog.github.PublicationFormatter;
import com.worklog.worklog.github.PublishResult;
import com.worklog.worklog.github.RepoUnavailableException;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import com.worklog.worklog.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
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
    /** Igual a coluna daily_summary.text: a lista simples de 50 registros de 2000 caracteres cabe. */
    public static final int MAX_TEXT = 120000;

    private final DailySummaryRepository summaries;
    private final AiUsageRepository usage;
    private final EntryRepository entries;
    private final GeminiService gemini;
    private final UserClock userClock;
    private final PublicationFormatter formatter;
    private final GitHubAppClient github;
    private final InstallationService installations;
    private final AppUserRepository users;
    private final Clock clock;

    public SummaryService(DailySummaryRepository summaries, AiUsageRepository usage, EntryRepository entries,
                          GeminiService gemini, UserClock userClock, PublicationFormatter formatter,
                          GitHubAppClient github, InstallationService installations, AppUserRepository users,
                          Clock clock) {
        this.summaries = summaries;
        this.usage = usage;
        this.entries = entries;
        this.gemini = gemini;
        this.userClock = userClock;
        this.formatter = formatter;
        this.github = github;
        this.installations = installations;
        this.users = users;
        this.clock = clock;
    }

    public record PublishOutcome(String commitSha, boolean alreadyUpToDate) {
    }

    /**
     * Publica o resumo de hoje no repositorio da pessoa.
     *
     * Tudo acontece numa transacao que segura a trava da linha do resumo (SELECT ... FOR UPDATE). Se chegar
     * uma segunda chamada (clique duplo, ou o job ao mesmo tempo), ela espera; quando entra, ve o resumo ja
     * publicado e responde "ja estava em dia", sem um segundo commit.
     *
     * Erros do GitHub nao desfazem a transacao: nada e gravado antes da chamada ao GitHub, e assim o que vem
     * antes (por exemplo o rascunho gerado pelo job e a cota da IA) e o que vem no tratamento do erro (instalacao
     * marcada como quebrada) ficam gravados. O resumo e os registros nao mudam.
     */
    @Transactional(noRollbackFor = GitHubException.class)
    public PublishOutcome publish(AppUser u, boolean confirmFirst) {
        LocalDate day = userClock.today(u);
        DailySummary summary = lockedSummary(u.getId(), day)
                .filter(s -> s.getText() != null && !s.getText().isBlank())
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NO_SUMMARY",
                        "Gere ou escreva o resumo antes de publicar."));

        if (summary.getStatus() == SummaryStatus.PUBLISHED && !summary.isAlteredAfterPublish()) {
            return new PublishOutcome(summary.getCommitSha(), true);
        }
        if (!u.isFirstPublishConfirmed() && !confirmFirst) {
            throw new ApiException(HttpStatus.CONFLICT, "FIRST_PUBLISH_CONFIRMATION_REQUIRED",
                    "Confira a prévia e confirme a sua primeira publicação.");
        }
        GithubInstallation installation = installations.of(u)
                .orElseThrow(() -> noInstallation());
        if (installation.getStatus() == InstallationStatus.BROKEN) {
            throw new ApiException(HttpStatus.CONFLICT, "INSTALLATION_BROKEN",
                    "O Worklog perdeu o acesso ao seu repositório. Instale o app de novo e escolha o repositório.");
        }
        if (installation.getRepoFullName() == null) {
            throw noInstallation();
        }

        List<EntryLine> lines = u.isIncludeEntries() ? entryLines(u, day) : List.of();
        PublicationDoc doc = formatter.format(day, summary.getText(), themesOf(summary), lines);

        PublishResult result;
        try {
            result = github.upsertFile(installation.getInstallationId(), installation.getRepoFullName(), doc,
                    new CommitAuthor(u.getLogin(), u.getNoreplyEmail()));
        } catch (InstallationRevokedException e) {
            installations.markBroken(u);
            throw e;
        } catch (RepoUnavailableException e) {
            installations.clearRepo(u);
            throw e;
        }

        summary.setStatus(SummaryStatus.PUBLISHED);
        summary.setCommitSha(result.commitSha());
        summary.setPublishedAt(clock.instant());
        summary.setAlteredAfterPublish(false);
        summaries.save(summary);
        if (!u.isFirstPublishConfirmed()) {
            AppUser fresh = users.findById(u.getId()).orElseThrow();
            fresh.setFirstPublishConfirmed(true);
            u.setFirstPublishConfirmed(true);
        }
        return new PublishOutcome(result.commitSha(), false);
    }

    /** Ponto unico onde a linha e lida para publicar (com trava). */
    private java.util.Optional<DailySummary> lockedSummary(Long userId, LocalDate day) {
        return summaries.findByUserIdAndDayForUpdate(userId, day);
    }

    private List<EntryLine> entryLines(AppUser u, LocalDate day) {
        ZoneId zone = ZoneId.of(u.getZone());
        return entries.findByUserIdAndDayOrderByCreatedAtAscIdAsc(u.getId(), day).stream()
                .map(e -> new EntryLine(e.getCreatedAt().atZone(zone).toLocalTime(), e.getText()))
                .toList();
    }

    private static ApiException noInstallation() {
        return new ApiException(HttpStatus.CONFLICT, "NO_INSTALLATION",
                "Instale o Worklog no GitHub e escolha o repositório antes de publicar.");
    }

    @Transactional
    public DailySummary generate(AppUser u, boolean plainList) {
        return doGenerate(u, plainList);
    }

    /**
     * Usado pelo job: garante um rascunho para hoje. Se ja existe texto (inclusive editado pela pessoa), fica.
     * Senao tenta a IA e, se ela falhar ou a cota acabar, usa a lista simples. A troca acontece aqui dentro
     * (chamada interna, sem passar pelo proxy transacional), entao a falha da IA nao marca a transacao
     * do job para ser desfeita.
     */
    @Transactional
    public void ensureDraftForJob(AppUser u) {
        boolean hasText = summaries.findByUserIdAndDay(u.getId(), userClock.today(u))
                .map(s -> s.getText() != null && !s.getText().isBlank()).orElse(false);
        if (hasText) {
            return;
        }
        try {
            doGenerate(u, false);
        } catch (ApiException e) {
            doGenerate(u, true);
        }
    }

    private DailySummary doGenerate(AppUser u, boolean plainList) {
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
