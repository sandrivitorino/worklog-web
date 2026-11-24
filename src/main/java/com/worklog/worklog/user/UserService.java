package com.worklog.worklog.user;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final AppUserRepository users;

    public UserService(AppUserRepository users) {
        this.users = users;
    }

    /**
     * Chamado a cada login com GitHub. Cria a pessoa na primeira vez; nas outras, so atualiza o login
     * (a pessoa pode ter trocado o nome de usuario no GitHub; o id nunca muda) e mantem as configuracoes.
     */
    @Transactional
    public AppUser upsertFromGitHub(long githubId, String login) {
        String noreply = githubId + "+" + login + "@users.noreply.github.com";
        AppUser user = users.findByGithubId(githubId).orElse(null);
        if (user == null) {
            return users.save(new AppUser(githubId, login, noreply));
        }
        user.setLogin(login);
        user.setNoreplyEmail(noreply);
        return user;
    }
}
