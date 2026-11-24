package com.worklog.worklog.web;

import org.springframework.http.HttpStatus;

/**
 * Erro de regra de negocio com status HTTP, codigo estavel (para o JavaScript decidir o que mostrar)
 * e mensagem em pt-BR que pode ir direto para a tela. Os services lancam; o ApiExceptionHandler responde.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
