package com.worklog.worklog.user;

import com.worklog.worklog.security.CurrentUser;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * "Apagar minha conta". O banco apaga em cascata (ON DELETE CASCADE) os registros, resumos, a instalacao
 * e o uso da IA. Os arquivos ja publicados no GitHub sao da pessoa e ficam la; o app pode ser
 * desinstalado nas configuracoes do GitHub.
 */
@RestController
public class AccountController {

    private final AppUserRepository users;
    private final CurrentUser currentUser;

    public AccountController(AppUserRepository users, CurrentUser currentUser) {
        this.users = users;
        this.currentUser = currentUser;
    }

    @DeleteMapping("/api/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteMe(HttpServletRequest request) throws ServletException {
        users.deleteById(currentUser.get().getId());
        users.flush();
        request.logout();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate(); // o token OAuth da sessao vai junto
        }
    }
}
