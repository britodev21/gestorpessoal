# Gestor Pessoal na VPS (prévia)

Sobe o app inteiro com Docker Compose: PostgreSQL 18, backend (JRE 21) e nginx com o PWA, que repassa `/api` ao backend (docs/architecture.md §9). O banco fica num volume do Docker e só é acessível de dentro da rede do Compose.

## Primeira vez

1. Na VPS, com Docker e o plugin Compose instalados, copie o repositório (ou um `git archive` do branch) e entre nesta pasta.
2. `cp .env.example .env`. Preencha o endereço público e gere cada segredo com `openssl rand -base64 24` (o `JWT_SECRET` com `openssl rand -base64 32`). O `.env` nunca vai para o git.
3. Escolha o HTTPS. Ele é obrigatório: o cookie de sessão é `Secure`, e sem HTTPS o login não funciona.
   - **A VPS já tem um proxy nas portas 80/443** (nginx, Traefik, Caddy): aponte o domínio para `http://127.0.0.1:${HTTP_PORT}` e rode `docker compose up -d --build`.
   - **As portas 80/443 estão livres:** rode `docker compose --profile https up -d --build`. O Caddy tira o certificado sozinho para `PUBLIC_HOST`.
4. Abra `PUBLIC_URL` e crie a conta.

## Atualizar

```sh
git pull   # ou copie a versão nova
docker compose up -d --build   # (+ --profile https se usar o Caddy)
```

As migrações do Flyway rodam quando o backend sobe.

## Limitações da prévia

- **"Esqueci a senha":** ainda não manda e-mail. O link aparece no log do backend: `docker compose logs backend | grep -i senha`.
- **Backup:** ainda não há backup diário (fica para a fase 8). Para guardar uma cópia na hora:
  `docker compose exec db pg_dump -U postgres -Fc gestorpessoal > gestor-$(date +%F).dump`.
