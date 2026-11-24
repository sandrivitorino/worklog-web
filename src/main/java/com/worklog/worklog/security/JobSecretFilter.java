package com.worklog.worklog.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Protege /internal/** (o agendador do GitHub Actions chama POST /internal/jobs/run).
 *
 * O segredo vem no cabecalho X-Job-Secret e e comparado com MessageDigest.isEqual, que leva o mesmo tempo
 * para qualquer valor errado. Uma comparacao comum (equals) para no primeiro caractere diferente, e medir
 * esse tempo permitiria adivinhar o segredo aos poucos.
 */
public class JobSecretFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Job-Secret";
    static final String ROLE = "ROLE_JOB";

    private final byte[] secret;

    public JobSecretFilter(String secret) {
        this.secret = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + "/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String given = request.getHeader(HEADER);
        // Segredo vazio na configuracao nunca libera nada.
        if (secret.length == 0 || given == null
                || !MessageDigest.isEqual(secret, given.getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"code\":\"UNAUTHENTICATED\",\"message\":\"Segredo do agendador ausente ou incorreto.\"}");
            return;
        }
        // Autentica so esta requisicao (nada vai para a sessao).
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "agendador", null, AuthorityUtils.createAuthorityList(ROLE)));
        SecurityContextHolder.setContext(context);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
