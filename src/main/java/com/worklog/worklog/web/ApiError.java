package com.worklog.worklog.web;

/** Corpo de toda resposta de erro da API: {"code": "...", "message": "..."}. */
public record ApiError(String code, String message) {
}
