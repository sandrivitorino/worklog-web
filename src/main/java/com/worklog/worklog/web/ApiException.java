package com.worklog.worklog.web;

import org.springframework.http.HttpStatus;

/** Erro de regra de negócio: status HTTP, código estável para o front-end e mensagem pronta para a tela. */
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
