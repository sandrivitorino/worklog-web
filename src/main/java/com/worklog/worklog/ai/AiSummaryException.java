package com.worklog.worklog.ai;

/** A IA não conseguiu gerar o resumo. A mensagem pode ir direto para a tela. */
public class AiSummaryException extends RuntimeException {

    public AiSummaryException(String message) {
        super(message);
    }

    public AiSummaryException(String message, Throwable cause) {
        super(message, cause);
    }
}
