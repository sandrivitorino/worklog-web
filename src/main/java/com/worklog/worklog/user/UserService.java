package com.worklog.worklog.user;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final AppUserRepository users;

    public UserService(AppUserRepository users) {
        this.users = users;
    }

    /** Chamado a cada login. Cria a pessoa na primeira vez; depois só atualiza o login (o id do GitHub não muda). */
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
