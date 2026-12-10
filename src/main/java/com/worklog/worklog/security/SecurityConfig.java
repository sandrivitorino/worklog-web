package com.worklog.worklog.security;

import com.worklog.worklog.user.UserService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Páginas públicas: entrada, privacidade, estáticos e o fluxo de login. /internal/** exige o segredo do
 * agendador. O resto exige login: 401 em JSON na API, redirecionamento para a entrada nas páginas.
 * CSRF no modo SPA: token no cookie XSRF-TOKEN, devolvido pelo JavaScript no cabeçalho X-XSRF-TOKEN.
 */
@Configuration
public class SecurityConfig {

    /** Token OAuth só na sessão, para sumir no logout (o padrão do Spring guarda num mapa que sobrevive a ele). */
    @Bean
    OAuth2AuthorizedClientRepository authorizedClientRepository() {
        return new HttpSessionOAuth2AuthorizedClientRepository();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            UserService userService,
                                            OAuth2AuthorizedClientRepository authorizedClients,
                                            @Value("${worklog.job-secret}") String jobSecret) throws Exception {
        PathPatternRequestMatcher.Builder path = PathPatternRequestMatcher.withDefaults();

        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login.html", "/privacidade.html", "/css/**", "/js/**", "/img/**",
                                "/favicon.ico", "/oauth2/**", "/login/oauth2/**", "/error").permitAll()
                        .requestMatchers("/internal/**").hasRole("JOB")
                        .anyRequest().authenticated())
                .addFilterBefore(new JobSecretFilter(jobSecret), AnonymousAuthenticationFilter.class)
                .csrf(csrf -> csrf
                        .spa()
                        .ignoringRequestMatchers(path.matcher("/internal/**")))
                .oauth2Login(login -> login
                        .loginPage("/login.html")
                        .authorizedClientRepository(authorizedClients)
                        .successHandler((request, response, authentication) -> {
                            OAuth2User principal = (OAuth2User) authentication.getPrincipal();
                            userService.upsertFromGitHub(CurrentUser.githubId(principal), principal.getAttribute("login"));
                            SimpleUrlAuthenticationSuccessHandler toHome = new SimpleUrlAuthenticationSuccessHandler("/");
                            toHome.setAlwaysUseDefaultTargetUrl(true);
                            toHome.onAuthenticationSuccess(request, response, authentication);
                        }))
                .logout(logout -> logout
                        .logoutSuccessUrl("/login.html?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID"))
                .exceptionHandling(ex -> ex
                        .defaultAuthenticationEntryPointFor(apiUnauthorized(), path.matcher("/api/**"))
                        .defaultAuthenticationEntryPointFor(new LoginUrlAuthenticationEntryPoint("/login.html"), path.matcher("/**")));

        return http.build();
    }

    private static AuthenticationEntryPoint apiUnauthorized() {
        return (request, response, ex) -> {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"code\":\"UNAUTHENTICATED\",\"message\":\"Entre de novo para continuar.\"}");
        };
    }
}
