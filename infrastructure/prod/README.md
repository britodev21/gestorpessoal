# Gestor Pessoal na VPS (prévia)

Sobe o app inteiro com Docker Compose: PostgreSQL 18, backend (JRE 21) e nginx com o PWA, que repassa `/api` ao backend (docs/architecture.md §9 e §10.10). O banco fica num volume do Docker e só é acessível de dentro da rede do Compose.

Há dois jeitos:

- **`docker-compose.vps.yml`** (o da prévia na VPS da Hostinger): usa as imagens prontas do GitHub Container Registry, atrás do Traefik da VPS. Nada é compilado na VPS.
- **`docker-compose.yml`**: compila na própria máquina, para uma VPS qualquer, com o Caddy opcional para o HTTPS.

Os dois têm o mesmo endurecimento: nginx sem root na porta 8080, backend e web com sistema de arquivos só leitura e `/tmp` em memória, `no-new-privileges`, sem capabilities extras, logs limitados a 3 arquivos de 10 MB e `healthcheck` no banco, no backend (`/actuator/health`, que o nginx não expõe) e no web.

## Como a prévia é publicada

1. O trabalho revisado é integrado ao `main` e enviado ao GitHub.
2. O workflow **Publicação** roda:
   - os **testes** (backend contra um PostgreSQL 18 de serviço e frontend: lint, testes e build);
   - as **imagens** `gestorpessoal-{db,backend,web}:sha-xxxxxxx` (os 7 primeiros caracteres do commit);
   - o **teste de fumaça** (`smoke.sh`), que sobe as três imagens com este Compose e confere a página, o manifesto, os cabeçalhos, o cadastro, uma conta e o envio de um extrato;
   - só então a marca **`latest`** passa para as imagens novas.
3. Na VPS, o projeto `gestorpessoal` é atualizado (baixa a `latest` e recria os contêineres). As migrações do Flyway rodam quando o backend sobe.

Fora do `main`, todo push e PR roda só os testes (workflow **Testes**).

## Voltar versão

No `.env` do projeto na VPS, defina `GESTOR_TAG` com a marca de uma publicação anterior (aparece no workflow e em <https://github.com/britodev21?tab=packages>) e atualize o projeto:

```sh
GESTOR_TAG=sha-1a2b3c4
```

Para voltar a acompanhar as publicações, apague a linha (o padrão é `latest`). Cuidado: uma versão anterior não desfaz migrações do Flyway que a mais nova já aplicou.

## Primeira vez (docker-compose.yml, compilando na máquina)

1. Na VPS, com Docker e o plugin Compose instalados, copie o repositório e entre nesta pasta.
2. `cp .env.example .env`. Preencha o endereço público e gere cada segredo com `openssl rand -base64 24` (o `JWT_SECRET` com `openssl rand -base64 32`). O `.env` nunca vai para o git.
3. Escolha o HTTPS. Ele é obrigatório: o cookie de sessão é `Secure`, e sem HTTPS o login não funciona.
   - **A VPS já tem um proxy nas portas 80/443** (nginx, Traefik, Caddy): aponte o domínio para `http://127.0.0.1:${HTTP_PORT}` e rode `docker compose up -d --build`.
   - **As portas 80/443 estão livres:** rode `docker compose --profile https up -d --build`. O Caddy tira o certificado sozinho para `PUBLIC_HOST`.
4. Abra `PUBLIC_URL` e crie a conta.

## Backup

**Não há backup automático**, por decisão do usuário em 2026-12-09 (decisão 109): o banco fica só no volume da VPS. Se a VPS ou o volume se perderem, os dados se perdem.

Para guardar uma cópia na hora (na VPS, nesta pasta):

```sh
docker compose -f docker-compose.vps.yml exec -T db pg_dump -U postgres -Fc gestorpessoal > gestor-$(date +%F).dump
```

Para restaurar uma cópia num banco vazio:

```sh
docker compose -f docker-compose.vps.yml exec -T db pg_restore -U postgres -d gestorpessoal --clean --if-exists < gestor-AAAA-MM-DD.dump
```

## Limitações da prévia

- **"Esqueci a senha":** manda o e-mail pela caixa `nao-responda@brunobrito.tech` (Hostinger, `smtp.hostinger.com:465`), com limite de 100 envios por dia. Sem `MAIL_HOST` no `.env`, o link aparece no log do backend.

## Planos e Mercado Pago (fase 13)

- **Preço e teste:** `PRO_PRICE` (padrão `19.90`, por mês) e `TRIAL_DAYS` (padrão `14`) no `.env`. Mudar e rodar `vps_docker_update` basta.
- **Ligar o pagamento:** pôr no `.env` o token de acesso de produção da conta do Mercado Pago (`MP_ACCESS_TOKEN`) e a chave secreta do webhook (`MP_WEBHOOK_SECRET`). Sem o token, "Assinar o Pro" responde 503 e a tela avisa que o pagamento ainda não está disponível.
- **Webhook:** no painel do Mercado Pago (Suas integrações > Webhooks), cadastrar `https://gestor.brunobrito.tech/api/v1/webhooks/mercadopago` com o evento "Planos e assinaturas" (`subscription_preapproval`). A chave secreta mostrada ali é o `MP_WEBHOOK_SECRET`.

## Endereço

- **Principal:** https://gestor.brunobrito.tech (`PUBLIC_HOST`). O registro A `gestor` aponta para o IP da VPS, no DNS da Hostinger.
- **Antigo:** https://gestor.177-7-51-65.sslip.io continua servindo o app (`EXTRA_HOST`), para quem instalou por ele. Para tirar, apague o `EXTRA_HOST` do `.env`.
