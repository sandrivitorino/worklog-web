package com.worklog.worklog.job;

import com.worklog.worklog.config.UserClock;
import com.worklog.worklog.entry.EntryRepository;
import com.worklog.worklog.github.GitHubException;
import com.worklog.worklog.github.GithubInstallation;
import com.worklog.worklog.github.InstallationRevokedException;
import com.worklog.worklog.github.InstallationService;
import com.worklog.worklog.github.InstallationStatus;
import com.worklog.worklog.summary.SummaryService;
import com.worklog.worklog.summary.SummaryStatus;
import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * Envio automatico. O GitHub Actions chama POST /internal/jobs/run a cada 15 minutos.
 *
 * Cada pessoa e tratada na sua propria transacao, que comeca travando a linha dela com
 * FOR UPDATE SKIP LOCKED: se duas execucoes rodarem juntas, a segunda pula quem a primeira ja pegou.
 * Dentro da trava, as condicoes sao conferidas de novo (alguem pode ter publicado nesse meio tempo).
 * A falha de uma pessoa nunca interrompe as outras.
 */
@Service
public class PublishJobService {

    private static final Logger log = LoggerFactory.getLogger(PublishJobService.class);

    private enum Outcome { PUBLISHED, SKIPPED, FAILED }

    private final AppUserRepository users;
    private final EntryRepository entries;
    private final InstallationService installations;
    private final SummaryService summaries;
    private final UserClock userClock;
    private final TransactionTemplate perUser;

    public PublishJobService(AppUserRepository users, EntryRepository entries, InstallationService installations,
                             SummaryService summaries, UserClock userClock, PlatformTransactionManager txManager) {
        this.users = users;
        this.entries = entries;
        this.installations = installations;
        this.summaries = summaries;
        this.userClock = userClock;
        this.perUser = new TransactionTemplate(txManager);
    }

    public JobResult runDue() {
        int published = 0, skipped = 0, failed = 0;
        List<Long> candidates = users.findAutoPublishCandidates();
        for (Long id : candidates) {
            Outcome outcome;
            try {
                outcome = perUser.execute(status -> processOne(id));
            } catch (RuntimeException e) {
                // So o tipo do erro vai para o log: mensagens de integracoes podem trazer detalhes sensiveis.
                log.warn("Envio automatico falhou para a pessoa {}: {}", id, e.getClass().getSimpleName());
                outcome = Outcome.FAILED;
            }
            switch (outcome) {
                case PUBLISHED -> published++;
                case SKIPPED -> skipped++;
                case FAILED -> failed++;
            }
        }
        JobResult result = new JobResult(published, skipped, failed);
        log.info("Envio automatico: {}", result);
        return result;
    }

    private Outcome processOne(long userId) {
        AppUser u = users.lockById(userId).orElse(null);
        if (u == null || !isDue(u)) {
            return Outcome.SKIPPED; // outra execucao ja esta com esta pessoa, ou ainda nao e a hora
        }
        summaries.ensureDraftForJob(u);
        try {
            return summaries.publish(u, false).alreadyUpToDate() ? Outcome.SKIPPED : Outcome.PUBLISHED;
        } catch (InstallationRevokedException e) {
            // publish ja marcou a instalacao como quebrada; retornar (em vez de lancar) deixa isso ser gravado.
            log.info("Instalacao revogada para a pessoa {}; marcada como quebrada", userId);
            return Outcome.FAILED;
        } catch (GitHubException e) {
            // Retornar em vez de lancar grava o rascunho e a cota da IA: a proxima execucao so tenta publicar
            // de novo, sem chamar o Gemini outra vez.
            log.warn("Envio automatico falhou no GitHub para a pessoa {}: {}", userId, e.getClass().getSimpleName());
            return Outcome.FAILED;
        }
    }

    private boolean isDue(AppUser u) {
        if (!u.isAutoPublish() || !u.isFirstPublishConfirmed()) {
            return false;
        }
        GithubInstallation installation = installations.of(u).orElse(null);
        if (installation == null || installation.getStatus() != InstallationStatus.ACTIVE
                || installation.getRepoFullName() == null) {
            return false;
        }
        if (userClock.localTime(u).isBefore(u.getPublishTime())) {
            return false;
        }
        var today = userClock.today(u);
        if (entries.countByUserIdAndDay(u.getId(), today) == 0) {
            return false;
        }
        return summaries.today(u)
                .map(s -> s.getStatus() != SummaryStatus.PUBLISHED || s.isAlteredAfterPublish())
                .orElse(true);
    }
}
