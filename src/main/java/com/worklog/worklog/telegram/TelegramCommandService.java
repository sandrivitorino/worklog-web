package com.worklog.worklog.telegram;

import com.worklog.worklog.ai.AiSummaryException;
import com.worklog.worklog.entity.Task;
import com.worklog.worklog.github.GitHubException;
import com.worklog.worklog.github.GitHubService;
import com.worklog.worklog.service.TaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Interpreta os comandos recebidos pelo bot.
 * Roda em segundo plano (@Async): o webhook responde ao Telegram na hora,
 * e o Telegram para de reenviar a mesma mensagem enquanto a IA e o GitHub trabalham.
 */
@Service
public class TelegramCommandService {

    private static final Logger log = LoggerFactory.getLogger(TelegramCommandService.class);
    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int LIMITE_TELEGRAM = 4000;

    static final String AJUDA = """
            Comandos:
            /task <descrição> - registra uma task
            /today - tasks de hoje
            /list - todas as tasks
            /summary - resumo de hoje feito pela IA
            /commit - envia o resumo de hoje para o GitHub
            /edit <id> <novo texto> - edita uma task
            /delete <id> - apaga uma task
            O <id> é o número que aparece em /today e /list (ex: #12).""";

    private final TaskService taskService;
    private final GitHubService gitHubService;
    private final TelegramClient telegram;

    private final AtomicBoolean processandoCommit = new AtomicBoolean(false);

    public TelegramCommandService(TaskService taskService, GitHubService gitHubService, TelegramClient telegram) {
        this.taskService = taskService;
        this.gitHubService = gitHubService;
        this.telegram = telegram;
    }

    @Async
    public void processarAsync(Long chatId, String mensagem) {
        processar(chatId, mensagem);
    }

    public void processar(Long chatId, String mensagem) {
        try {
            String texto = mensagem.trim();
            String[] partes = texto.split("\\s+", 2);
            // "/task@MeuBot" (usado em grupos) vira "/task"
            String comando = partes[0].split("@", 2)[0].toLowerCase();
            String argumento = partes.length > 1 ? partes[1].trim() : "";

            switch (comando) {
                case "/start", "/help" -> responder(chatId, AJUDA);
                case "/task" -> registrar(chatId, argumento);
                case "/today" -> listarHoje(chatId);
                case "/list" -> listarTodas(chatId);
                case "/summary" -> resumir(chatId);
                case "/commit" -> commitar(chatId);
                case "/edit" -> editar(chatId, argumento);
                case "/delete" -> deletar(chatId, argumento);
                default -> responder(chatId, "Comando não reconhecido. Mande /help para ver os comandos.");
            }
        } catch (RuntimeException e) {
            log.error("Erro inesperado ao processar '{}'", mensagem, e);
            responder(chatId, "Algo deu errado do meu lado 😢 Tente de novo em instantes.");
        }
    }

    private void registrar(Long chatId, String descricao) {
        if (descricao.isEmpty()) {
            responder(chatId, "Task vazia! Você precisa adicionar uma descrição.\nEx: /task implementei integração com API");
            return;
        }
        if (descricao.length() > Task.TAMANHO_MAXIMO) {
            responder(chatId, "Task muito longa. O limite é " + Task.TAMANHO_MAXIMO + " caracteres.");
            return;
        }
        Task task = taskService.salvarTask(descricao);
        responder(chatId, "Task #" + task.getId() + " salva com sucesso!");
    }

    private void listarHoje(Long chatId) {
        List<Task> tasks = taskService.listarTasksDeHoje();
        if (tasks.isEmpty()) {
            responder(chatId, "Hoje você não registrou nenhuma task :(");
            return;
        }
        StringBuilder sb = new StringBuilder("Tasks de hoje:\n\n");
        tasks.forEach(t -> sb.append(linha(t)));
        responder(chatId, sb.toString());
    }

    private void listarTodas(Long chatId) {
        List<Task> tasks = taskService.listarTasks();
        if (tasks.isEmpty()) {
            responder(chatId, "Nenhuma task encontrada 😢");
            return;
        }
        Map<LocalDate, List<Task>> porDia = new LinkedHashMap<>();
        for (Task task : tasks) {
            porDia.computeIfAbsent(task.getData().toLocalDate(), d -> new java.util.ArrayList<>()).add(task);
        }
        StringBuilder sb = new StringBuilder();
        porDia.forEach((dia, lista) -> {
            sb.append("📅 ").append(dia.format(DATA_BR)).append("\n");
            lista.forEach(t -> sb.append(linha(t)));
            sb.append("\n");
        });
        responder(chatId, sb.toString());
    }

    private void resumir(Long chatId) {
        try {
            Optional<String> resumo = taskService.gerarResumoHojeComIA();
            responder(chatId, resumo.orElse("Hoje você não registrou nenhuma task :("));
        } catch (AiSummaryException e) {
            responder(chatId, e.getMessage());
        }
    }

    private void commitar(Long chatId) {
        if (!processandoCommit.compareAndSet(false, true)) {
            responder(chatId, "Já estou processando um commit... ⏳");
            return;
        }
        try {
            responder(chatId, "Gerando resumo... ⏳");
            Optional<String> resumo = taskService.gerarResumoHojeComIA();
            if (resumo.isEmpty()) {
                responder(chatId, "Hoje você não registrou nenhuma task, então não há nada para enviar.");
                return;
            }
            gitHubService.publicarResumoDoDia(resumo.get());
            responder(chatId, "Enviado para o GitHub 🚀");
        } catch (AiSummaryException | GitHubException e) {
            // Nada e publicado quando a IA ou o GitHub falham.
            responder(chatId, e.getMessage());
        } finally {
            processandoCommit.set(false);
        }
    }

    private void editar(Long chatId, String argumento) {
        String[] partes = argumento.split("\\s+", 2);
        Optional<Long> id = parseId(partes[0]);
        if (id.isEmpty() || partes.length < 2 || partes[1].isBlank()) {
            responder(chatId, "Informe o id da task e o novo texto.\nEx: /edit 12 corrigi bugs");
            return;
        }
        if (partes[1].length() > Task.TAMANHO_MAXIMO) {
            responder(chatId, "Texto muito longo. O limite é " + Task.TAMANHO_MAXIMO + " caracteres.");
            return;
        }
        boolean ok = taskService.editarTask(id.get(), partes[1].trim());
        responder(chatId, ok ? "Task #" + id.get() + " atualizada ✏️" : "Não existe task #" + id.get() + " ❌");
    }

    private void deletar(Long chatId, String argumento) {
        Optional<Long> id = parseId(argumento);
        if (id.isEmpty()) {
            responder(chatId, "Informe o id da task.\nEx: /delete 12");
            return;
        }
        boolean ok = taskService.deletarTask(id.get());
        responder(chatId, ok ? "Task #" + id.get() + " removida ✅" : "Não existe task #" + id.get() + " ❌");
    }

    private static Optional<Long> parseId(String texto) {
        try {
            long id = Long.parseLong(texto.trim().replace("#", ""));
            return id > 0 ? Optional.of(id) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static String linha(Task task) {
        return "#" + task.getId() + " - " + task.getDescricao() + "\n";
    }

    private void responder(Long chatId, String texto) {
        // O Telegram recusa mensagens com mais de 4096 caracteres.
        if (texto.length() > LIMITE_TELEGRAM) {
            texto = texto.substring(0, LIMITE_TELEGRAM) + "\n...";
        }
        telegram.enviarMensagem(chatId, texto);
    }
}
