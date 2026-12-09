# Gestor Pessoal

SaaS de organização, controle e acompanhamento financeiro pessoal: contas a pagar e a receber, parcelas, recorrências, cartão de crédito, saldo real por conta e importação de extratos.

## Documentação

A documentação é a referência central do projeto. Nada é implementado sem estar descrito nela.

- [Arquitetura](docs/architecture.md): intenção, decisões, segurança, estrutura e fases de entrega
- [Banco de dados](docs/database.md): DER, tabelas, restrições e isolamento multitenant (RLS)
- [Regras de negócio](docs/business-rules.md): regras numeradas (`RN-xx`) e enums
- [Planos de implementação](docs/superpowers/plans/): um plano por fase

## Stack

Java 21 · Spring Boot 4.2 · PostgreSQL 18 · Flyway · React 19 + Vite + TypeScript · PWA · Docker (deploy)

## Como rodar localmente

### Pré-requisitos

- Java 21
- Node.js 24+
- PostgreSQL 18 rodando em `localhost:5432`, com acesso de superusuário (`postgres`)

### 1. Banco de dados (uma vez)

Cria os papéis `gestor_owner` (Flyway) e `gestor_app` (aplicação, sem superusuário e sujeito ao RLS) e os bancos `gestorpessoal` e `gestorpessoal_test`. O script pode ser executado mais de uma vez.

```bash
psql -h localhost -U postgres -d postgres -f infrastructure/db/init-roles.sql
```

As senhas padrão são só para desenvolvimento. Para usar outras, passe `-v owner_password=... -v app_password=...` e ajuste `backend/src/main/resources/application-dev.yaml`.

### 2. Backend (porta 8080)

```bash
cd backend
./mvnw spring-boot:run
```

O perfil `dev` é o padrão. As migrações do Flyway rodam na inicialização. Sem servidor de e-mail configurado, o link de redefinição de senha aparece no log.

### 3. Frontend (porta 5173)

```bash
cd frontend
npm install
npm run dev
```

Abra http://localhost:5173. O Vite repassa `/api` para o backend.

## Testes

```bash
cd backend && ./mvnw verify          # testes de integração contra o PostgreSQL real (banco gestorpessoal_test)
cd frontend && npm test              # Vitest
cd frontend && npm run lint          # oxlint
cd frontend && npm run build         # checagem de tipos + build de produção com PWA
```

## Configuração de produção

As variáveis estão em [`backend/.env.example`](backend/.env.example). Em produção, use `SPRING_PROFILES_ACTIVE=prod` e configure todas elas.

## Testes automáticos e deploy

- Todo push e PR roda os testes do backend e do frontend no GitHub Actions (`.github/workflows/testes.yml`).
- A prévia roda numa VPS com Docker Compose. O push no branch `deploy-fase5` testa, constrói as imagens, faz um teste de fumaça e só então publica. Como atualizar, voltar versão e copiar o banco: [`infrastructure/prod/README.md`](infrastructure/prod/README.md).
- Não há backup automático do banco por enquanto (decisão do usuário, `docs/architecture.md` §10.10).
