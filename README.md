# Worklog

**Diário de aprendizado com resumo por IA, versionado no GitHub.**

Você registra numa frase o que fez ou aprendeu no dia ("hoje li sobre APIs REST"), mesmo sem escrever código. No fim do dia, uma IA (Gemini) transforma os registros num resumo curto, e o Worklog publica esse resumo como um arquivo no **seu** repositório do GitHub.

> _GIF do fluxo: entrar com GitHub → registrar → gerar resumo → publicar (a gravar)._

## O problema

Quem estuda programação todo dia nem sempre escreve código: tem dia de leitura, de aula, de reunião. O histórico do GitHub fica vazio e o registro do que foi aprendido se perde. O Worklog começou como um bot de Telegram pessoal e virou um serviço web para qualquer pessoa.

## Como funciona

1. Você entra com o GitHub e instala o app do Worklog **só no repositório** onde os resumos vão ficar.
2. Ao longo do dia, escreve mensagens soltas na tela principal.
3. O Worklog gera um rascunho do resumo com IA (até 3 por dia) ou monta a lista simples dos registros.
4. Você revisa, edita e publica. Ou deixa o envio automático publicar no horário escolhido (só depois da primeira publicação, que é sempre manual).

O arquivo fica em `logs/AAAA/MM/AAAA-MM-DD.md`, com a mensagem de commit `docs(worklog): resumo de 24/11/2026 (oauth, github-apps)`. O autor do commit é você (e-mail `noreply` do GitHub), então ele conta no seu gráfico de contribuições.

## Arquitetura

```mermaid
flowchart LR
    U[Navegador<br/>HTML + JS] -->|sessão + CSRF| C[Controllers]
    subgraph Spring Boot
      C --> S[Services<br/>registros, resumo, publicação, job]
      S --> R[(PostgreSQL<br/>Flyway)]
      S --> G[GeminiService]
      S --> H[GitHubAppClient]
    end
    G -->|JSON estruturado| Gemini[(Gemini API)]
    H -->|JWT do app → token de instalação ~1h| GH[(GitHub API)]
    A[GitHub Actions<br/>a cada 15 min] -->|POST /internal/jobs/run<br/>X-Job-Secret| C
```

Camadas: `controller` → `service` → `repository`. Controllers só traduzem HTTP; as regras ficam nos services.

## Decisões (e por quê)

- **GitHub App, não OAuth App.** O token de um OAuth App costuma enxergar todos os repositórios e teria de ser guardado por muito tempo. Com um GitHub App, a pessoa instala o app só no repositório de logs. A cada publicação, o servidor assina um JWT com a chave do app e troca por um token de instalação que dura cerca de 1 hora. **Nenhum token de longa duração é guardado.**
- **O `installation_id` é verificado, nunca confiado.** Ele volta do GitHub como parâmetro de URL, que pode ser forjado. Antes de salvar, o servidor pergunta ao GitHub (`GET /user/installations`, com o token da própria pessoa) se aquele id é dela.
- **Agendador externo (GitHub Actions).** Hospedagem gratuita dorme sem tráfego, e um `@Scheduled` interno não dispara com o app dormindo. O workflow chama o endpoint protegido a cada 15 minutos, o que também acorda o app.
- **PostgreSQL.** Os dados são relacionais e o desenho depende de recursos que o Postgres entrega bem: `UNIQUE(user_id, dia)`, `SELECT ... FOR UPDATE SKIP LOCKED` (duas execuções do job nunca publicam duas vezes), fusos e migrations com Flyway.
- **O arquivo do dia é regenerado inteiro.** Em vez de ir acrescentando seções, cada publicação reescreve o arquivo a partir dos dados do dia (usando o `sha` atual). Publicar duas vezes nunca duplica texto. Se o arquivo mudou no GitHub no meio do caminho, o servidor busca o `sha` novo e tenta uma vez mais.
- **Clique duplo = um commit.** A publicação trava a linha do resumo; a segunda chamada espera e encontra o resumo já publicado.
- **Texto do usuário nunca quebra nada.** No arquivo publicado, `<`, `>` e `&` viram texto. JSON é sempre montado por serialização, SQL sempre com parâmetros.

## Segurança

- Segredos só em variáveis de ambiente; nada em código, logs ou URLs.
- O token OAuth do login fica só na sessão do servidor e some no logout.
- CSRF com cookie `XSRF-TOKEN` + cabeçalho `X-XSRF-TOKEN`; cookie de sessão `HttpOnly`, `SameSite=Lax` e `Secure` em produção.
- O segredo do agendador é comparado em tempo constante (`MessageDigest.isEqual`).
- Toda consulta é filtrada pela pessoa logada.

## Criar o GitHub App

Em **GitHub › Settings › Developer settings › GitHub Apps › New GitHub App**:

| Campo | Valor |
|---|---|
| Homepage URL | o endereço do Worklog (ex.: `https://worklog.exemplo.com`) |
| Callback URL | `<APP_URL>/login/oauth2/code/github` |
| Expire user authorization tokens | ligado (o token só é usado durante o login) |
| Request user authorization (OAuth) during installation | desligado |
| Setup URL | `<APP_URL>/github/installed`, com **Redirect on update** ligado |
| Webhook | desligado (Active desmarcado) |
| Repository permissions | **Contents: Read and write**, **Metadata: Read-only** |
| Where can this GitHub App be installed? | Any account |

Depois de criar:

1. Anote o **App ID**, o **Client ID** e o nome curto (o `<slug>` de `github.com/apps/<slug>`).
2. Gere um **client secret**.
3. Gere uma **private key** e converta para PKCS#8:
   ```sh
   openssl pkcs8 -topk8 -nocrypt -in chave-do-github.pem -out chave-pkcs8.pem
   ```
   No `.env` ou na hospedagem, a chave vai numa linha só, com `\n` no lugar das quebras de linha.

## Rodar localmente

Pré-requisitos: Docker (ou JDK 17+ e um Postgres).

```sh
cp .env.example .env      # preencha os valores
docker compose up --build # app em http://localhost:8080 + Postgres
```

Sem Docker: suba um Postgres, ajuste `DB_URL` no `.env` e rode `./mvnw spring-boot:run` (no Windows, `mvnw.cmd`). Para o login funcionar localmente, cadastre também `http://localhost:8080/login/oauth2/code/github` como callback no GitHub App e use `COOKIE_SECURE=false`.

Testes: `./mvnw -B verify`. Os testes que precisam do Postgres real (restrição única, `SKIP LOCKED`, concorrência) usam Testcontainers e são pulados quando não há Docker; os mesmos casos também rodam no H2.

## Produção

Variáveis de ambiente: veja `.env.example` (`DB_*`, `GITHUB_APP_*`, `WORKLOG_JOB_SECRET`, `GEMINI_API_KEY`; `PORT` vem da hospedagem). O `Dockerfile` gera uma imagem que roda como usuário sem privilégios.

Envio automático (`.github/workflows/job.yml`): em **Settings › Secrets and variables › Actions**, crie a variável `APP_URL` e o segredo `JOB_SECRET` (o mesmo valor de `WORKLOG_JOB_SECRET`).

> **Atenção:** o GitHub **pausa workflows agendados depois de 60 dias sem atividade no repositório**, e execuções agendadas podem **atrasar** em horários de pico. Se o envio automático parar, reative o workflow na aba Actions. A publicação manual continua funcionando.

## Privacidade

Os registros são enviados ao Gemini para gerar o resumo. No plano gratuito, o Google pode usar esse conteúdo para melhorar os produtos dele. A política completa está em `/privacidade.html`. A conta pode ser apagada pela própria pessoa, no menu da conta.

## Tecnologias

Java 17, Spring Boot 4 (Web MVC, Security com OAuth2 Login, Data JPA), Flyway, PostgreSQL, Jackson, JUnit 5, Mockito, `MockRestServiceServer`, Testcontainers, H2, Docker e GitHub Actions. Front-end em HTML, CSS e JavaScript puros, servidos pelo próprio Spring Boot.
