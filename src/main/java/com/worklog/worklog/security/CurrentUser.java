package com.worklog.worklog.security;

import com.worklog.worklog.user.AppUser;
import com.worklog.worklog.user.AppUserRepository;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Component;

/**
 * Quem esta logado. Os services recebem o AppUser daqui, e toda consulta e filtrada por ele:
 * o id nunca vem da requisicao, entao ninguem consegue agir em nome de outra pessoa.
 */
@Component
public class CurrentUser {

    private final AppUserRepository users;

    public CurrentUser(AppUserRepository users) {
        this.users = users;
    }

    public AppUser get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof OAuth2User principal)) {
            throw new AuthenticationCredentialsNotFoundException("Ninguem logado.");
        }
        Long githubId = githubId(principal);
        if (githubId == null) {
            throw new AuthenticationCredentialsNotFoundException("Login sem id do GitHub.");
        }
        return users.findByGithubId(githubId)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Pessoa não encontrada."));
    }

    static Long githubId(OAuth2User principal) {
        Object id = principal.getAttribute("id");
        if (id instanceof Number n) {
            return n.longValue();
        }
        if (id instanceof String s && !s.isBlank()) {
            return Long.parseLong(s);
        }
        return null;
    }
}
