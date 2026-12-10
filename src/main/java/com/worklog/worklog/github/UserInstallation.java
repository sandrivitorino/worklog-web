package com.worklog.worklog.github;

/** Instalação visível para a pessoa, com o id da conta dona dela (pessoa ou organização). */
public record UserInstallation(long id, long accountId) {
}
