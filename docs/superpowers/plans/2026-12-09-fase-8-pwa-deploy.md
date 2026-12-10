# Fase 8 — PWA e deploy: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deixar o app instalável e atualizável no celular, ajustado ao iPhone, e o deploy da prévia com testes automáticos, contêineres endurecidos e volta de versão.

**Architecture:**
- **PWA:** `services/pwa.ts` guarda dois estados fora do React: a instalação (`beforeinstallprompt`, iPhone, já instalado) e a versão nova (vinda do `registerSW` do vite-plugin-pwa). Os componentes leem com `useSyncExternalStore`. Só o `main.tsx` importa o módulo virtual.
- **Infra:** os arquivos do branch `deploy-fase5` entram no branch da fase. O CI roda os testes; a publicação constrói as imagens com a marca do commit, sobe tudo num teste de fumaça e só então move a `latest`.

**Tech Stack:** React 19, vite-plugin-pwa 2 (`registerType: 'prompt'`), Vitest e RTL; Docker Compose, nginx-unprivileged 1.29, GitHub Actions.

**Spec:** `docs/architecture.md` §8, §9, §10.10 e decisões 109–114.

## Global Constraints

- Nenhuma resposta de `/api` é cacheada pelo service worker (§8).
- Textos em pt-BR, exatamente: "Instalar app"; "Para instalar, toque em Compartilhar e depois em \"Adicionar à Tela de Início\"."; "Versão nova do app disponível."; "Atualizar".
- Atalhos: "Lançar despesa" `/movimentacoes/nova?tipo=EXPENSE`, "Lançar receita" `/movimentacoes/nova?tipo=INCOME`, "Importar extrato" `/movimentacoes/importar`.
- Conferência de versão nova: a cada 60 minutos e quando a página volta a ficar visível.
- Cor da barra do sistema: `#f4f6f3` no claro e `#0f1412` no escuro (o `--color-bg` de cada tema).
- Contêineres: logs `json-file` com `max-size: 10m` e `max-file: 3`; `no-new-privileges:true`; `cap_drop: [ALL]` no backend e no web.
- Nada de segredo no repositório nem impresso; nada no `main`; commit e push a cada passo.

## Review Focus

1. **Navegador sem `beforeinstallprompt` (Firefox, Safari no Mac):** o botão não aparece. → `pwa.test.ts › install is unavailable without the browser prompt`
2. **Pedido de instalação recusado:** o mesmo pedido só abre uma vez, então o botão some até o navegador oferecer de novo; aceito, some. → `pwa.test.ts › declining hides the option until the browser offers it again`
3. **Já aberto como app (standalone):** nada de "Instalar app", nem no iPhone. → `pwa.test.ts › standalone hides install on iPhone`
4. **CSP bloqueando algo do próprio app** (o `tema.js`, o service worker, o manifesto): conferido no navegador com o cabeçalho real antes do deploy e no teste de fumaça.
5. **Sistema de arquivos só leitura** derrubando o nginx ou o backend (pid, arquivos temporários, upload de 5 MB): o teste de fumaça sobe os contêineres como na VPS.

---

### Task 1: Infraestrutura no branch da fase

- **Create (copiados de `origin/deploy-fase5`):** `.github/workflows/imagens-previa.yml`, `backend/Dockerfile`, `backend/.dockerignore`, `frontend/Dockerfile`, `frontend/.dockerignore`, `frontend/nginx.conf`, `infrastructure/prod/*`.
- [ ] `git checkout origin/deploy-fase5 -- <arquivos>`; conferir que o diff contra `deploy-fase5` nesses caminhos é vazio.
- [ ] Commit `chore(infra): Docker, nginx e Compose da prévia entram no branch das fases`.

### Task 2: Estados do PWA (`services/pwa.ts`)

**Interfaces — Produces:**
- `type InstallOption = 'prompt' | 'ios' | 'none'`
- `startInstallWatch(win: Window = window): () => void` — escuta `beforeinstallprompt` (com `preventDefault`) e `appinstalled`.
- `installOption(): InstallOption`, `subscribeInstall(listener): () => void`, `useInstallOption(): InstallOption`
- `promptInstall(): Promise<boolean>` — chama `prompt()`, devolve `true` se aceito (aí a opção vira `'none'`).
- `markUpdateReady(apply: () => Promise<void>): void`, `useUpdateReady(): boolean`, `applyUpdate(): Promise<void>`
- `watchForUpdates(registration: Pick<ServiceWorkerRegistration, 'update'>, win: Window = window, everyMs = 3_600_000): () => void`
- `resetPwaState()` só para testes.

- [ ] Testes (`pwa.test.ts`), vermelhos primeiro:
  - `install is unavailable without the browser prompt` → `'none'`;
  - `browser prompt makes install available` → evento `beforeinstallprompt` ⇒ `'prompt'` e `preventDefault` chamado;
  - `declining keeps the install option` → `userChoice` `dismissed` ⇒ `false` e continua `'prompt'`;
  - `accepting hides the install option` → `accepted` ⇒ `true` e `'none'`; `appinstalled` também ⇒ `'none'`;
  - `iPhone outside the app gets instructions` → UA de iPhone, não standalone ⇒ `'ios'`;
  - `standalone hides install on iPhone` → `navigator.standalone` ou `display-mode: standalone` ⇒ `'none'`;
  - `update ready shows once marked and applies` → `markUpdateReady(fn)`, `applyUpdate()` chama `fn`;
  - `checks for updates hourly and when the page becomes visible` → timers falsos; `visibilitychange` com `visible`.
- [ ] Implementar; `main.tsx`: `startInstallWatch()` e `registerSW({ onNeedRefresh, onRegisteredSW })` de `virtual:pwa-register`; `vite.config.ts`: `registerType: 'prompt'`, manifesto com `id: '/'`, `scope: '/'`, `theme_color`/`background_color` `#f4f6f3`, `categories: ['finance']`, `shortcuts`; `tsconfig.app.json`: tipos `vite-plugin-pwa/client`.
- [ ] `npm test`, `npm run lint`, `npm run build` verdes. Commit.

### Task 3: "Instalar app" e "Atualizar"

**Interfaces — Consumes:** `useInstallOption`, `promptInstall`, `useUpdateReady`, `applyUpdate`.
- **Create:** `components/InstallApp.tsx` (+ css, teste), `components/UpdateBanner.tsx` (+ css, teste).
- **Modify:** `layouts/AppLayout.tsx` (no "Mais" e no rodapé do menu lateral, depois do tema; `UpdateBanner` junto do `OfflineBanner`), `layouts/AuthLayout.tsx` (`UpdateBanner`).
- [ ] Testes vermelhos: `InstallApp` não renderiza nada com `'none'`; com `'prompt'` chama `promptInstall` ao clicar; com `'ios'` o clique mostra o passo a passo (`aria-expanded`). `UpdateBanner` só aparece com versão nova e "Atualizar" chama `applyUpdate`. `AppLayout`: "Instalar app" dentro do "Mais".
- [ ] Implementar, verde, commit.

### Task 4: Ajustes mobile

- **Modify:** `index.html` (`viewport-fit=cover`, `apple-mobile-web-app-title` "Gestor", `apple-mobile-web-app-status-bar-style` `default`, `theme-color` `#f4f6f3`), `styles/global.css` (`select, textarea { font: inherit }`), `services/theme.ts` (`applyTheme` atualiza `meta[name=theme-color]`), `public/tema.js` (mesmo na primeira pintura).
- [ ] Teste vermelho em `theme.test.ts`: `applyTheme('dark', …)` põe `#0f1412` no `meta[name=theme-color]`; `'light'` põe `#f4f6f3`.
- [ ] Implementar, verde, commit.

### Task 5: Contêineres e nginx endurecidos

- **Modify:** `frontend/Dockerfile` (`nginxinc/nginx-unprivileged:1.29-alpine`, porta 8080, `security-headers.conf`), `frontend/nginx.conf` (`listen 8080`, `server_tokens off`, gzip, `include` dos cabeçalhos em cada `location`), `infrastructure/prod/docker-compose.vps.yml` (`${GESTOR_TAG:-latest}`, logs, `no-new-privileges`, `cap_drop`, `read_only` + `tmpfs`, healthcheck do backend e do web, porta 8080 no Traefik), `infrastructure/prod/docker-compose.yml` (mesmo endurecimento, `127.0.0.1:${HTTP_PORT}:8080`).
- **Create:** `frontend/security-headers.conf`, `infrastructure/prod/docker-compose.smoke.yml` (publica o web em `127.0.0.1:8080`), `infrastructure/prod/smoke.sh`.
- [ ] Conferir o CSP no navegador: `vite build` + `vite preview` com o cabeçalho do `security-headers.conf`; nenhum `securitypolicyviolation` em login, visão geral e importação.
- [ ] Commit.

### Task 6: Testes automáticos e publicação

- **Create:** `.github/workflows/testes.yml` (push fora do `deploy-fase5`, PR e `workflow_call`): `backend` com `postgres:18` de serviço, `init-roles.sql`, `./mvnw -B verify`; `frontend` com `npm ci`, `lint`, `test`, `build`.
- **Modify:** `.github/workflows/imagens-previa.yml`: `testes` (chama o anterior) → `imagens` (marca `sha-<7>`) → `fumaca` (`smoke.sh` com `GESTOR_TAG=sha-<7>`) → `latest` (`docker buildx imagetools create`).
- [ ] Push; conferir o run do `testes.yml` no branch da fase (verde).
- [ ] Commit.

### Task 7: Documentação, revisão visual e deploy

- [ ] `infrastructure/prod/README.md`: atualizar, voltar versão, cópia manual do banco, sem backup automático (decisão 109). `README.md`: seção de deploy e CI.
- [ ] Revisão visual 360 px e 1280 px, claro e escuro: "Mais" com "Instalar app", rodapé do menu lateral, faixa de versão nova; nenhum campo com fonte abaixo de 16 px no celular.
- [ ] Merge no `deploy-fase5`, acompanhar a publicação, atualizar o Compose do projeto na VPS (porta 8080) e conferir a prévia.

---

## Registro da execução (2026-12-09)

- Task 1: infra copiada do `deploy-fase5` sem diferença. Commit `799c848`.
- Task 2: `pwa.test.ts` vermelho (módulo inexistente), depois 11 verdes. Commit `7509151`.
- Task 3: `InstallApp`, `UpdateBanner` e os 2 testes novos do `AppLayout` vermelhos, depois verdes. Commit `34ce748`.
- Task 4: teste do `theme-color` vermelho (`#f4f6f3` em vez de `#0f1412`), depois verde. Commit `75f9410`.
- Revisão no navegador (build servido com os cabeçalhos do `security-headers.conf`, 360 e 1280 px, claro e escuro): nenhuma violação de CSP, nenhum campo abaixo de 16 px no celular, `theme-color` certo nos dois temas. O fluxo real de versão nova (o `sw.js` muda, `registration.update()`, faixa, "Atualizar") achou o defeito abaixo. Commit `fcc3eea`.
- Task 5 e 6: commit `43415dc`. O workflow Testes passou de primeira no branch (run 48420382486: backend e frontend).
- Suíte local do frontend: 297 testes.

**Rulings**

- Ruling: recusar o pedido de instalação esconde o botão até o navegador oferecer de novo, e não "continua lá" como o plano dizia. O Chrome só deixa abrir o mesmo pedido uma vez (um segundo `prompt()` dá erro). Custo se errado: nenhum, porque o navegador volta a oferecer.
- Ruling: o texto do iPhone virou "Para instalar, toque em Compartilhar…", sem "No iPhone:", porque o mesmo texto aparece no iPad. Custo se errado: só o texto.
- Ruling: `clientsClaim: true` e recarga própria no `controllerchange`. O `registerSW` só recarrega quando a página já era controlada ao abrir; na primeira visita o "Atualizar" não fazia nada (visto no navegador). Custo se errado: o service worker novo assume as abas abertas na primeira visita, o que só afeta o cache do app shell.
- Ruling: o Caddy (perfil `https` do `docker-compose.yml`) parou de mandar HSTS, porque o nginx já manda e o cabeçalho sairia duplicado. Custo se errado: nenhum.
- Ruling: o teste de fumaça aceita 2 linhas ou mais no extrato enviado, porque o cabeçalho só é decidido no passo das colunas. Custo se errado: a fumaça deixaria passar uma contagem errada de linhas, o que os testes do backend já cobrem.
