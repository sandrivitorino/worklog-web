package com.worklog.worklog.web;

import com.worklog.worklog.github.GitHubException;
import com.worklog.worklog.github.InstallationRevokedException;
import com.worklog.worklog.github.RepoUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Traduz excecoes em respostas JSON padronizadas. Nenhum detalhe interno (stack trace, SQL) vai para a tela. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> api(ApiException e) {
        return ResponseEntity.status(e.getStatus()).body(new ApiError(e.getCode(), e.getMessage()));
    }

    @ExceptionHandler(InstallationRevokedException.class)
    ResponseEntity<ApiError> revoked(InstallationRevokedException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("INSTALLATION_BROKEN", e.getMessage()));
    }

    @ExceptionHandler(RepoUnavailableException.class)
    ResponseEntity<ApiError> repoGone(RepoUnavailableException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("REPO_UNAVAILABLE", e.getMessage()));
    }

    @ExceptionHandler(GitHubException.class)
    ResponseEntity<ApiError> github(GitHubException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(new ApiError("GITHUB_ERROR", e.getMessage()));
    }

    @ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
    ResponseEntity<ApiError> unauthenticated(AuthenticationCredentialsNotFoundException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiError("UNAUTHENTICATED", "Entre de novo para continuar."));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiError> unreadable(HttpMessageNotReadableException e) {
        return ResponseEntity.badRequest().body(new ApiError("BAD_REQUEST", "Pedido em formato inválido."));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiError> illegalArgument(IllegalArgumentException e) {
        log.info("Pedido invalido: {}", e.getMessage());
        return ResponseEntity.badRequest().body(new ApiError("BAD_REQUEST", "Pedido inválido."));
    }
}
