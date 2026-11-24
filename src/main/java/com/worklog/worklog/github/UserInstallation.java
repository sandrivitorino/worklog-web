package com.worklog.worklog.github;

/** Uma instalacao que o token da pessoa enxerga, com o id da conta dona dela (pessoa ou organizacao). */
public record UserInstallation(long id, long accountId) {
}
