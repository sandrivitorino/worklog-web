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
 * Envio automático, disparado pelo PublishScheduler (de dentro do app) e por POST /internal/jobs/run.
 * Cada pessoa vai numa transação própria que começa travando a linha dela com FOR UPDATE SKIP LOCKED: duas
 * execuções juntas nunca pegam a mesma pessoa. As condições são conferidas de novo dentro da trava, e a falha
 * de uma pessoa não interrompe as outras.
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
                // Só o tipo do erro vai para o log: mensagens de integrações podem ter dados sensíveis.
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
            return Outcome.SKIPPED; // outra execução está com esta pessoa, ou ainda não é a hora
        }
        summaries.ensureDraftForJob(u);
        try {
            return summaries.publish(u, false).alreadyUpToDate() ? Outcome.SKIPPED : Outcome.PUBLISHED;
        } catch (InstallationRevokedException e) {
            // publish já marcou a instalação como quebrada; retornar em vez de lançar grava isso.
            log.info("Instalação revogada para a pessoa {}; marcada como quebrada", userId);
            return Outcome.FAILED;
        } catch (GitHubException e) {
            // Retornar em vez de lançar grava o rascunho e a cota: a próxima execução não chama o Gemini de novo.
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
