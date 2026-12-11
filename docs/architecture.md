# Arquitetura — Gestor Pessoal

> **Documento de referência central.** Junto com [`database.md`](database.md) e [`business-rules.md`](business-rules.md), ele define o que existe no sistema. Nenhuma tabela, coluna, módulo ou regra nova entra no código sem antes estar descrita nestes documentos. Se a implementação precisar divergir, o documento é atualizado primeiro, no mesmo commit.

Status: **proposta para aprovação** — 2026-12-06

---

## 1. Intenção

SaaS de organização financeira pessoal, vendido por assinatura para pessoas físicas.

O centro do produto é responder duas perguntas com confiança:

1. **O que vai sair e entrar, e quando?** Contas a pagar, receitas previstas, parcelas, faturas de cartão e recorrências.
2. **Quanto eu tenho de fato?** Saldo real de cada conta, calculado a partir das movimentações.

O sistema é multitenant desde o primeiro dia. A unidade de isolamento é o **espaço financeiro (tenant)**, não o usuário, para que contas compartilhadas (família) possam ser ativadas no futuro sem reconstruir o banco.

## 2. Objetivos, não-objetivos e anti-objetivos

### Objetivos do MVP

1. Cadastro, login e recuperação de senha.
2. Multitenancy com isolamento garantido no banco (RLS).
3. Contas financeiras e categorias.
4. Receitas, despesas, transferências e saldo por conta.
5. Lançamentos previstos a pagar e a receber, com vencimento, quitação parcial, juros e desconto.
6. Recorrências (inclusive salário) e parcelamentos gerando lançamentos previstos automaticamente.
7. Cartão de crédito básico: compras à vista e parceladas com categoria, faturas e pagamento da fatura.
8. Dashboard e agenda financeira com saldo projetado.
9. Importação de extratos CSV/XLSX com prévia, validação e confirmação.
10. PWA instalável, responsiva, funcionando conectada.

### Não-objetivos do MVP (previstos na modelagem, implementados depois)

- Cartão além do básico: rotativo, juros e encargos, estornos, cartões adicionais, importação de fatura.
- Empréstimos e financiamentos.
- Compartilhamento do espaço com outras pessoas (convites, papéis ADMIN/MEMBER).
- Integração bancária automática (Open Finance).
- Planos, assinaturas e cobrança.
- Notificações (e-mail/push) de vencimento.
- Alterações financeiras offline.
- Múltiplas moedas (somente BRL).
- Orçamentos, metas e subcategorias (aparecem nas imagens de referência, mas não estão no escopo).
- Parcelamentos a receber (valores a receber usam lançamento manual ou recorrência, RN-37).

### Anti-objetivos (é falha, mesmo que "funcione")

- Saldo de conta que não bate com saldo inicial + movimentações.
- Dado de um tenant visível ou alterável a partir de outro, por qualquer caminho (API, job, importação, relatório).
- Gasto ou receita contados duas vezes (lançamento previsto + quitação, compra no cartão + pagamento da fatura, salário previsto + salário do extrato).
- Histórico financeiro apagado fisicamente.
- Importar o mesmo extrato duas vezes gerando lançamentos duplicados.
- Estrutura (tabela, coluna, endpoint, regra) criada no código sem estar nestes documentos.

## 3. Decisões de arquitetura

| Decisão | Definição |
|---|---|
| Arquitetura | Monólito modular |
| Backend | Java 21 + Spring Boot 4.2 (Maven), pacote base `tech.brunobrito.gestorpessoal` |
| Frontend | React + Vite + TypeScript |
| Estilo | CSS puro (CSS Modules + variáveis CSS), sem framework de CSS nem biblioteca de componentes |
| Banco | PostgreSQL 18 |
| Multitenancy | Banco compartilhado, isolamento lógico por `tenant_id` + Row Level Security |
| Autenticação | Spring Security; JWT de acesso + refresh token em cookie HttpOnly |
| API | REST, JSON |
| Migrações | Flyway |
| Deploy | Docker Compose em VPS |
| Aplicação móvel | PWA (somente online) |
| Testes de integração | Sempre contra PostgreSQL real (nunca H2), por causa do RLS |

## 4. Abordagens consideradas

### 4.1 Pagamento x movimentação (decidido em 2026-12-06)

O rascunho original tinha uma tabela `payments` e uma tabela `transactions`, e cada pagamento gerava uma transação.

| Abordagem | Como funciona | Trade-off |
|---|---|---|
| A) Separadas | `payments` + `payment_allocations`; cada pagamento gera uma `transaction` | O mesmo dinheiro fica registrado em duas tabelas que precisam bater. É a origem clássica de saldo inconsistente. |
| **B) O pagamento é a transação** ✅ | Não existe `payments`. `payment_allocations` liga a `transaction` diretamente ao lançamento previsto | Uma única fonte para o dinheiro que saiu. Quando um pagamento quita contas de categorias diferentes, a categoria vem de cada conta quitada, não da transação. |

**Escolhida: B**, pelo usuário. Coerente com o princípio do projeto de não manter valores derivados independentes que possam divergir.

### 4.2 Transferências

| Abordagem | Trade-off |
|---|---|
| **Uma linha com origem e destino** (`financial_account_id` + `destination_account_id`) ✅ | Atômica por natureza, nada a parear. O cálculo de saldo considera as duas pontas. |
| Duas linhas ligadas (saída + entrada) | Pareamento pode quebrar; dobra o volume; mais regras para manter consistência. |

**Escolhida: uma linha** (decisão desta proposta).

### 4.3 Correção de lançamentos

| Abordagem | Trade-off |
|---|---|
| **Cancelamento lógico** (status `CANCELED` + motivo + data, sem apagar) ✅ | Simples; o lançamento errado sai do saldo e dos relatórios do mês certo; o histórico fica preservado e auditado. |
| Lançamento de estorno contrário | Fiel à contabilidade, mas na prática pessoal quase toda "exclusão" é correção de erro; gera ruído nas listas e exige regras de sinal nos relatórios. |

**Escolhida: cancelamento lógico** (decisão desta proposta). Estorno real de compra (reembolso) fica para depois do MVP.

### 4.4 Receitas previstas (decidido em 2026-12-06)

O rascunho original só tinha obrigações (`payables`). O usuário decidiu que receitas previstas (salário, freela, aluguel a receber) entram no MVP.

| Abordagem | Trade-off |
|---|---|
| **Uma tabela com direção** (`scheduled_entries.direction` = `OUT`/`IN`) ✅ | Recorrência, quitação parcial, atraso, agenda e importação funcionam igual para os dois lados. A tabela foi renomeada de `payables` para `scheduled_entries` para o nome não mentir. |
| Tabela `receivables` separada | Duplica regras, telas e consultas da agenda e do saldo projetado. |

### 4.5 Cartão de crédito no MVP (decidido em 2026-12-06)

O usuário decidiu antecipar o **cartão básico** para o MVP (fase 5): sem ele, o gasto no cartão só aparecia como uma despesa única no pagamento da fatura, sem categorias. O modelo é o do documento original: compra = despesa na conta do cartão; pagamento da fatura = transferência. Rotativo, juros, estornos e importação de fatura ficam fora.

## 5. Estrutura do repositório

```
gestorpessoal/
├── backend/                         Spring Boot
│   └── src/main/java/tech/brunobrito/gestorpessoal/
│       ├── auth/            cadastro, login, tokens, recuperação de senha
│       ├── user/            dados do usuário
│       ├── tenant/          espaços financeiros, membros, contexto do tenant
│       ├── account/         contas financeiras e saldo
│       ├── category/        categorias
│       ├── transaction/     receitas, despesas, transferências
│       ├── schedule/        lançamentos previstos (a pagar e a receber) e alocações
│       ├── recurrence/      regras de recorrência e geração
│       ├── installment/     parcelamentos
│       ├── creditcard/      cartões, compras e faturas (fase 5)
│       ├── loan/            empréstimos (pós-MVP)
│       ├── importation/     importação CSV/XLSX
│       ├── dashboard/       consultas de dashboard e agenda
│       ├── notification/    notificações (pós-MVP)
│       ├── subscription/    planos e assinaturas (pós-MVP)
│       └── shared/          segurança, contexto de tenant, erros, auditoria, dinheiro, datas
│   └── src/main/resources/db/migration/   migrações Flyway
├── frontend/                        React + Vite
│   └── src/
│       ├── components/  layouts/  pages/  modules/
│       ├── services/    hooks/    contexts/  styles/
├── infrastructure/
│   ├── db/              scripts de criação de papéis do banco
│   └── docker/          Dockerfiles, docker-compose, nginx
└── docs/
    ├── architecture.md  database.md  business-rules.md
    └── imagens-exemplo/ referências visuais
```

### 5.1 Organização interna de cada módulo do backend

```
<modulo>/
├── api/             controllers REST + DTOs (records) de request/response
├── application/     serviços de caso de uso (@Transactional), interface pública do módulo
├── domain/          entidades, enums, regras de domínio
└── infrastructure/  repositórios e consultas
```

**Regra de dependência:** um módulo usa outro **apenas** pelos serviços de `application/` dele. Nunca acessa repositórios ou entidades de outro módulo diretamente. `shared/` pode ser usado por todos e não depende de nenhum módulo. A forma de verificar isso automaticamente (Spring Modulith ou ArchUnit) fica a critério do implementador, mas **deve existir um teste** que falhe quando a regra for violada.

## 6. Segurança

### 6.1 Autenticação

- **Cadastro**: nome, e-mail e senha. Numa única transação de banco cria `users`, `tenants`, `tenant_members` (OWNER) e copia as categorias padrão para o novo tenant. Verificação de e-mail fica fora do MVP.
- **Senha**: `DelegatingPasswordEncoder` do Spring (bcrypt), mínimo de 8 caracteres e máximo de 72 bytes em UTF-8 (limite do bcrypt; senha mais longa é recusada com 400, nunca truncada).
- **Token de acesso**: JWT assinado pelo próprio backend, validade de **15 minutos**, `sub` = id do usuário. Validado pelo `spring-boot-starter-security-oauth2-resource-server` (já no `pom.xml`). O tenant **não** vai no token. Algoritmo e gestão da chave ficam a critério do implementador; a chave vem de variável de ambiente.
- **Refresh token**: valor aleatório opaco (256 bits), guardado no banco apenas como hash SHA-256, validade de **30 dias**, **rotacionado a cada uso**. Reuso de um token já rotacionado revoga toda a família (sinal de roubo). Exceção: reuso de um token rotacionado há menos de **30 segundos** é tratado como corrida entre abas. A resposta é 401, mas a família não é revogada, e o frontend tenta de novo uma vez com o cookie novo. Enviado como cookie `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth`.
- **No frontend**, o token de acesso fica só em memória. Ao recarregar a página, o frontend chama `/auth/refresh` para obter um novo.
- **Logout**: revoga o refresh token atual.
- **Recuperação de senha**: token aleatório, guardado como hash, validade de 1 hora, uso único. A resposta é idêntica exista ou não o e-mail. Ao redefinir a senha, todos os refresh tokens do usuário são revogados. O e-mail é enviado por SMTP (`spring-boot-starter-mail`) configurado por variáveis de ambiente; em desenvolvimento o link é apenas registrado no log.
- **Limite de tentativas** (em memória, por instância, janela fixa): login, 20 por IP e 10 por e-mail a cada 15 minutos; recuperação de senha, 10 por IP e 3 por e-mail por hora. Acima do limite, 429 com `Retry-After`, exceto na recuperação por e-mail, em que o excesso é ignorado em silêncio para não revelar se o e-mail existe.
- **Eventos de autenticação** vão para o log da aplicação, não para `audit_logs`: `auth.register.success`, `auth.login.success`, `auth.login.failure` (com o motivo), `auth.login.rate_limited`, `auth.password_reset.requested`, `auth.password_reset.completed` e `auth.refresh.reuse_detected` (possível roubo de sessão). Nunca registram senha nem e-mail: o e-mail vira uma referência curta (prefixo do SHA-256). Em produção, o log sai em JSON (`LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`), com esses dados como campos.

### 6.2 Contexto do tenant em cada requisição

1. A requisição chega com `Authorization: Bearer <jwt>` e o header `X-Tenant-Id`.
2. Após autenticar, um filtro confere em `tenant_members` se o usuário tem vínculo `ACTIVE` com aquele tenant e se o tenant está `ACTIVE`. Se não, responde **403**. Header ausente ou que não é UUID → **400**. O valor do header nunca é usado sem essa validação.
3. O resultado vai para um `TenantContext` da requisição (tenantId, userId, papel).
4. Endpoints que não dependem de tenant (`/auth/**`, `/me`, `/me/tenants`) não exigem o header.
5. **Toda** transação de banco que acessa tabelas com RLS executa, antes do primeiro acesso a elas:
   ```sql
   SELECT set_config('app.current_tenant', :tenantId, true);  -- true = vale só nesta transação
   ```
   Transações que só tocam tabelas sem RLS (autenticação, filtro de vínculo, listagem de tenants pelo job) não definem contexto. No **cadastro** (RN-60), a ordem dentro da mesma transação é: inserir usuário e tenant → obter o id do tenant → `set_config` → copiar as categorias.

   O mecanismo (por exemplo, sobrescrever `doBegin` do `JpaTransactionManager`, ou um aspecto) fica a critério do implementador, desde que:
   - o valor seja definido com escopo de transação (`is_local = true`), para nunca vazar entre conexões reaproveitadas pelo pool;
   - `spring.jpa.open-in-view=false`;
   - nenhum acesso ao banco aconteça fora de transação.
6. Se o contexto não for definido, as políticas de RLS retornam **zero linhas** e recusam escritas. Esquecer de definir é seguro (falha fechada), nunca vaza.
7. No frontend, após o login, `GET /api/v1/me/tenants`. Havendo um único tenant, ele é selecionado automaticamente. O id do tenant ativo fica em `localStorage`.

### 6.3 Papéis no PostgreSQL

| Papel | Uso | Permissões |
|---|---|---|
| `gestor_owner` | Dono do schema; usado **somente** pelo Flyway | DDL |
| `gestor_app` | Usado pela aplicação em tempo de execução | `NOSUPERUSER NOBYPASSRLS`; DML conforme [`database.md` §5](database.md#5-permissões-do-papel-da-aplicação) |

A aplicação **nunca** conecta como dono das tabelas: o dono ignora RLS (por isso também usamos `FORCE ROW LEVEL SECURITY`). A criação dos papéis é feita por script em `infrastructure/db/` (exige superusuário, portanto fora do Flyway). As permissões (`GRANT`) ficam nas migrações.

**Jobs que atravessam tenants** (como a geração de recorrências) não usam papel com `BYPASSRLS`: listam os tenants ativos (tabela sem RLS) e processam cada um em sua própria transação com o contexto definido.

### 6.4 Demais proteções

- Identificadores UUID (v7).
- Chaves estrangeiras compostas `(tenant_id, id)` entre tabelas do mesmo tenant ([`database.md` §1](database.md#1-convenções)).
- Auditoria das operações financeiras ([`business-rules.md` RN-70](business-rules.md#auditoria)).
- Backups diários com teste de restauração (§9).
- Não armazenamos número de cartão, CVV nem dados bancários sensíveis.

## 7. API REST

- Prefixo: `/api/v1`.
- JSON com nomes em camelCase.
- **Valores monetários trafegam como string decimal** (`"1234.56"`), nunca como número de ponto flutuante. No Java, sempre `BigDecimal` com escala 2.
- Datas no formato ISO (`2026-12-06`); instantes em ISO-8601 com fuso.
- Erros no formato Problem Details (RFC 9457), nativo do Spring.
- Listas paginadas com `page`, `size` e `sort`. Exceção: contas e categorias, que são listas pequenas e voltam inteiras. A lista de movimentações (fase 2) tem ordem fixa e ainda não aceita `sort` (§10.3).
- Validação de entrada com Bean Validation.
- Documentação OpenAPI: recomendada, ferramenta a critério do implementador.

## 8. Frontend

- React + Vite + **TypeScript**, React Router.
- **CSS puro**: CSS Modules por componente + tokens globais (cores, espaçamentos, tipografia) em variáveis CSS. Sem Tailwind e sem bibliotecas de componentes.
- **Ícones**: `lucide-react` (só ícones SVG, sem componentes de interface). Os nomes gravados em `categories.icon` são nomes de ícones do Lucide; um nome desconhecido aparece com um ícone genérico.
- Gerenciamento de estado do servidor e biblioteca de gráficos: a critério do implementador (gráficos decididos na fase de dashboard).
- Interface em pt-BR. Moeda formatada com `Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })`. Datas em `dd/MM/aaaa`.
- Mobile-first e responsivo.
- **Referência visual**: [`docs/imagens-exemplo/`](imagens-exemplo/) e as referências de 2026-12-09 em [`docs/imagens-exemplo/referencias-ui/`](imagens-exemplo/referencias-ui/README.md) (§10.8). A disposição do dashboard segue o Wise (§10.8), e as cores também, desde 2026-12-09 (§10.11): carvão neutro e amarelo pastel, no lugar do verde do painel "Money".
- **PWA**: manifest + service worker cacheando apenas o *app shell* (HTML, JS, CSS, ícones). Respostas da API com dados financeiros **não** são cacheadas. Sem conexão, a aplicação mostra um aviso e bloqueia qualquer alteração.
- Em desenvolvimento, o Vite faz proxy de `/api` para o backend (sem CORS). Em produção, frontend e API ficam na mesma origem via nginx.

## 9. Infraestrutura

### Desenvolvimento local

- PostgreSQL 18 instalado na máquina (Docker não está instalado no momento).
- Banco `gestorpessoal` com os papéis de §6.3, criados por `infrastructure/db/init-roles.sql`.
- Testes de integração usam um banco de teste no PostgreSQL local. Quando houver Docker, o implementador pode migrar para Testcontainers, sem mudar os testes.

### Produção (fase 8)

- VPS com Docker Compose: `postgres:18`, backend (JRE 21) e nginx servindo o build do frontend e fazendo proxy de `/api`.
- HTTPS obrigatório.
- Backup diário com `pg_dump`, retenção de 14 dias, cópia fora da VPS e teste de restauração mensal. **Adiado por decisão do usuário em 2026-12-09:** por enquanto o banco fica só na VPS, sem backup (§10.10).

## 10. Fases de entrega

Cada fase é uma **fatia vertical** (banco + backend + frontend + testes) e segue o ciclo: **planejar → implementar → testar → revisar → integrar**.

| Fase | Entrega | Tabelas criadas |
|---|---|---|
| 0 — Fundação | Papéis do banco, Flyway, mecanismo de RLS e testes de isolamento, cadastro/login/refresh/logout/recuperação, criação do tenant no cadastro, esqueleto do frontend (rotas, layout, telas de auth, manifest PWA) | `users`, `tenants`, `tenant_members`, `refresh_tokens`, `password_reset_tokens`, `default_categories`, `categories`, `audit_logs` |
| 1 — Contas e categorias | CRUD e arquivamento de contas; CRUD de categorias | `financial_accounts` |
| 2 — Movimentações | Receitas, despesas, transferências, cancelamento, saldo por conta | `transactions` |
| 3 — Lançamentos previstos | A pagar e a receber: cadastro, quitação (parcial, juros, desconto, vários lançamentos), atraso, sugestão de quitação (RN-19) | `scheduled_entries`, `payment_allocations` |
| 4 — Recorrências e parcelamentos | Regras (inclusive salário), job de geração, parcelamento em boleto/carnê | `recurrence_rules`, `installment_plans`, `installments` |
| 5 — Cartão de crédito (básico) | Cartão, compras à vista e parceladas, faturas, pagamento da fatura | `credit_cards`, `invoices`, `invoice_items` |
| 6 — Dashboard e agenda | Visão geral, calendário financeiro e saldo projetado (§10.7) | — |
| 7 — Importação | Upload, mapeamento, prévia, deduplicação, quitação e transferência pela revisão, confirmação | `import_batches`, `import_rows` |
| 8 — PWA e deploy | Instalação, ajustes mobile, Docker, VPS, testes automáticos (backups adiados pelo usuário, §10.10) | — |
| Pós-MVP | Cartão avançado, empréstimos, compartilhamento, notificações, planos | `loan_contracts`, `plans`, `subscriptions`, `notifications` |

Fluxo de trabalho:

- Cada fase em uma branch própria (`fase-N-nome`), com commit a cada passo e push para o GitHub.
- A fase só é integrada ao `main` depois de testes passando e revisão.
- Migrações Flyway já integradas ao `main` **nunca** são editadas; mudanças entram em uma nova migração.
- Cada fase cria só as tabelas e colunas que usa. Colunas que apontam para tabelas de fases futuras (por exemplo, `scheduled_entries.invoice_id`) são adicionadas na fase que cria a tabela referenciada.
- **Cada fase começa com um alinhamento** que define telas, fluxos e endpoints da fase. O resultado é registrado nestes documentos e aprovado pelo usuário antes do plano. O implementador não aprova as próprias mudanças nos documentos.

### 10.1 Endpoints da fase 0

| Método e rota | Função |
|---|---|
| `POST /api/v1/auth/register` | Cadastro (RN-60); devolve token de acesso e define o cookie de refresh. Desde a fase 2, o corpo aceita `timezone` (fuso IANA do aparelho), que vira o fuso do espaço criado |
| `POST /api/v1/auth/login` | Login; idem |
| `POST /api/v1/auth/refresh` | Troca o refresh token (cookie) por um novo token de acesso, rotacionando o refresh |
| `POST /api/v1/auth/logout` | Revoga o refresh token atual e apaga o cookie |
| `POST /api/v1/auth/password/forgot` | Solicita a recuperação de senha (resposta sempre igual) |
| `POST /api/v1/auth/password/reset` | Redefine a senha com o token recebido por e-mail |
| `GET /api/v1/me` | Dados do usuário autenticado |
| `GET /api/v1/me/tenants` | Tenants em que o usuário tem vínculo ativo, com o papel e o fuso (`timezone`; desde a fase 1, para o frontend calcular "hoje" no fuso do espaço, RN-80) |
| `GET /api/v1/categories` | Lista as categorias do tenant ativo. É a primeira rota com `X-Tenant-Id` e serve para provar o isolamento de ponta a ponta |

### 10.2 Fase 1 — Contas e categorias (alinhada em 2026-12-07)

> **Mudou depois:** no ajuste da fase 2, o saldo inicial saiu do cadastro da conta e virou uma movimentação (§10.3, "Ajuste: saldo inicial como movimentação"). O formulário, os campos `initialBalance` e `initialBalanceDate` e a auditoria do saldo inicial descritos abaixo deixaram de existir.

**Telas**

| Rota | Conteúdo |
|---|---|
| `/` (Visão geral) | Saldo total das contas ativas e a lista delas, com atalho para criar a primeira conta. Substitui a lista de categorias da fase 0 até o dashboard da fase 6 |
| `/contas` | Saldo total no topo, contas ativas (nome, tipo, saldo atual) e botão "Nova conta". As arquivadas ficam numa seção recolhida "Arquivadas (n)", com opção de reativar |
| `/contas/nova`, `/contas/:id` | Formulário em página própria: nome, tipo (Conta bancária, Carteira digital, Dinheiro), saldo inicial e a data desse saldo (padrão: hoje no fuso do espaço). O saldo negativo é informado pela opção "Saldo negativo", porque o teclado numérico do celular não tem sinal de menos. Na edição, botões para arquivar e excluir, com confirmação na própria página |
| `/categorias` | Abas Despesas e Receitas; cada categoria com ícone na sua cor; botão "Nova categoria"; arquivadas recolhidas, com opção de reativar |
| `/categorias/nova`, `/categorias/:id` | Nome, tipo, cor (paleta de 12) e ícone (grade de ícones); na edição, arquivar e excluir |

O menu lateral ganha "Contas" e "Categorias". Sem conexão, os botões que alteram dados ficam desabilitados (§8).

**Fluxos**

- Excluir conta ou categoria só é possível enquanto nada a referencia (RN-01, RN-02). Na fase 1 nada referencia ainda; a regra já vale para as fases seguintes. Quando a exclusão é recusada, a mensagem sugere arquivar.
- Arquivar conta exige saldo atual zero (RN-01). Categoria arquiva sem condição.
- Conta ou categoria arquivada não pode ser editada; é preciso reativá-la antes. Arquivar e reativar são idempotentes.
- Na fase 1 o saldo atual é o saldo inicial, porque as movimentações só chegam na fase 2.
- Na fase 1 o tipo de uma categoria sempre pode mudar, porque nada as referencia ainda. A checagem "tipo não muda com a categoria em uso" (RN-02) entra na fase 2, junto com a primeira tabela que referencia categorias.

**Endpoints** (todos exigem `X-Tenant-Id`)

| Método e rota | Função |
|---|---|
| `GET /api/v1/accounts` | Todas as contas do tenant (ativas e arquivadas), por nome, com o saldo atual |
| `POST /api/v1/accounts` | Cria. Corpo: `name`, `type` (`BANK`, `WALLET`, `CASH`), `initialBalance` (string decimal, pode ser negativo), `initialBalanceDate` (opcional; padrão: hoje no fuso do tenant; nunca no futuro). Responde 201 com a conta |
| `GET /api/v1/accounts/{id}` | Uma conta, com o saldo atual |
| `PUT /api/v1/accounts/{id}` | Substitui nome, tipo, saldo inicial e data. 409 se a conta estiver arquivada |
| `POST /api/v1/accounts/{id}/archive` | Arquiva. 409 se o saldo atual não for zero |
| `POST /api/v1/accounts/{id}/reactivate` | Reativa |
| `DELETE /api/v1/accounts/{id}` | Exclui. 409 se algo a referencia |
| `GET /api/v1/categories` | Todas as categorias (ativas e arquivadas), por tipo e nome |
| `POST /api/v1/categories` | Cria. Corpo: `name`, `type` (`INCOME`, `EXPENSE`), `color` (`#RRGGBB`), `icon` (nome do ícone: letras minúsculas, números e hífen, até 50) |
| `GET /api/v1/categories/{id}` | Uma categoria |
| `PUT /api/v1/categories/{id}` | Substitui nome, tipo, cor e ícone. 409 se arquivada, ou se o tipo mudar com a categoria em uso (RN-02) |
| `POST /api/v1/categories/{id}/archive` | Arquiva |
| `POST /api/v1/categories/{id}/reactivate` | Reativa |
| `DELETE /api/v1/categories/{id}` | Exclui. 409 se algo a referencia |

Resposta da conta: `id`, `name`, `type`, `initialBalance`, `initialBalanceDate`, `balance` (saldo atual), `active`. Resposta da categoria: `id`, `name`, `type`, `color`, `icon`, `active`. Arquivar e reativar respondem 200 com o recurso atualizado; excluir responde 204.

Erros: id inexistente ou de outro tenant → 404 (RN-62); nome repetido → 409 com o erro no campo `name` (contas: sem diferenciar maiúsculas; categorias: dentro do mesmo tipo); dados inválidos → 400.

**Auditoria (RN-70):** excluir, arquivar e reativar contas e categorias, e alterar o saldo inicial ou a data dele, geram um registro em `audit_logs` com o usuário e os valores antes e depois. Arquivar ou reativar algo que já está nesse estado não gera registro.

### 10.3 Fase 2 — Movimentações (alinhada em 2026-12-07)

**Banco:** migração com a tabela `transactions` como em `database.md` §3.4, sem a coluna `import_fingerprint` (fase 7). Outra migração muda o fuso padrão dos espaços para `America/Campo_Grande` (UTC-4), decisão do usuário em 2026-12-07, e passa os espaços existentes que estavam no padrão antigo (`America/Sao_Paulo`) para o novo. Ainda não há espaços em produção. Também a pedido do usuário, o cadastro passa a criar o espaço no fuso do aparelho (RN-60); o padrão só vale quando o fuso não vem ou não é reconhecido.

**Telas**

| Rota | Conteúdo |
|---|---|
| `/movimentacoes` | Movimentações de um mês, com navegação entre meses até o mês atual (padrão: o mês atual no fuso do espaço). No topo, receitas, despesas e o resultado do período (receitas − despesas; transferências ficam fora, RN-05). Filtros: conta, categoria, tipo e "Mostrar canceladas". O mês e os filtros ficam na URL (`?mes=2026-12&conta=…&categoria=…&tipo=…&canceladas=1`). Cada linha mostra data, descrição, categoria (ícone na cor dela) ou "Origem → Destino" na transferência, conta e valor: receita em verde com +, despesa em vermelho com −, transferência neutra. Canceladas aparecem riscadas, com a etiqueta "Cancelada". Carrega 50 por vez, com o botão "Carregar mais". Botão "Nova movimentação" |
| `/movimentacoes/nova` | Formulário em página própria. No topo, o tipo: Despesa, Receita ou Transferência (padrão: Despesa; `?tipo=` pré-seleciona). Campos: valor, data (padrão: hoje no fuso do espaço; nunca no futuro), conta (na transferência, "De" e "Para"), categoria do tipo escolhido (não aparece na transferência), descrição, meio de pagamento (opcional) e observações (opcional). Só contas e categorias ativas aparecem para escolher. Sem nenhuma conta ativa, o formulário mostra um atalho para criar uma |
| `/movimentacoes/:id` | O mesmo formulário para editar, e a seção "Cancelar movimentação", com motivo obrigatório e confirmação na própria página. Uma movimentação cancelada aparece só para leitura, com a data e o motivo do cancelamento |
| `/` (Visão geral) | Ganha os atalhos "Nova despesa", "Nova receita" e "Transferir" |
| `/contas/:id` | Ganha o link "Ver movimentações", que abre a lista filtrada pela conta |

O menu lateral ganha "Movimentações". Sem conexão, os botões que alteram dados ficam desabilitados (§8).

Quando a data é anterior à data do saldo inicial da conta, o formulário avisa que a movimentação fica no histórico e não altera o saldo atual (RN-03). O meio de pagamento oferece Pix, Boleto, Cartão de débito, Dinheiro, Transferência bancária, Débito automático e Outro. "Cartão de crédito" só aparece na fase 5, quando a compra no cartão passa a ser uma despesa na conta do cartão (RN-91). Antes disso, lançar o gasto na conta bancária com esse meio contaria o mesmo dinheiro de novo quando a fatura fosse paga.

**Fluxos**

- Receita e despesa exigem uma categoria ativa do mesmo tipo (RN-06). Transferência exige origem e destino diferentes e não tem categoria (RN-05).
- Movimentação nova ou editada só usa contas ativas (RN-01). Categoria arquivada não pode ser escolhida, mas uma movimentação que já a usa pode ser editada mantendo-a.
- A data nunca fica no futuro, no fuso do espaço (RN-07). Data anterior ao saldo inicial da conta é aceita e vira histórico (RN-03).
- Editar: tudo pode mudar, inclusive o tipo e as contas (RN-09, movimentação comum). Movimentação cancelada não pode ser editada.
- Cancelar exige motivo, não pode ser desfeito e tira a movimentação do saldo e dos totais (RN-08). Cancelar uma movimentação já cancelada é recusado.
- Movimentação que envolve uma conta arquivada não pode ser editada nem cancelada: isso mudaria o saldo de uma conta que só pôde ser arquivada porque estava zerada (RN-01). É preciso reativar a conta antes.
- Movimentações não são excluídas, só canceladas.
- Saldo atual de cada conta = saldo inicial + efeito das movimentações não canceladas com data igual ou posterior à data do saldo inicial (RN-03). Vale em todas as telas que já mostram saldo, e arquivar continua exigindo saldo zero. No ajuste abaixo, o saldo inicial passa a ser ele mesmo uma movimentação.
- A partir desta fase, o tipo de uma categoria usada por alguma movimentação, mesmo cancelada, não muda (RN-02). Conta ou categoria com movimentações, mesmo canceladas, não pode ser excluída, só arquivada (RN-01, RN-02).
- Alterações concorrentes esperam a vez, como na fase 1: duas edições da mesma movimentação, ou lançar numa conta enquanto ela é arquivada. A conta nunca fica arquivada com saldo.
- A sugestão de quitar um lançamento previsto parecido (RN-19) entra na fase 3, junto com os lançamentos previstos.

**Endpoints** (todos exigem `X-Tenant-Id`)

| Método e rota | Função |
|---|---|
| `GET /api/v1/transactions` | Lista paginada. Parâmetros opcionais: `from` e `to` (datas, inclusive), `accountId` (como origem ou destino), `categoryId`, `type`, `includeCanceled` (padrão `false`), `page` (padrão 0) e `size` (padrão 50, máximo 100). Ordem fixa: data mais recente primeiro e, no mesmo dia, a criada por último primeiro |
| `POST /api/v1/transactions` | Cria. Corpo: `type` (`INCOME`, `EXPENSE`, `TRANSFER`), `accountId`, `destinationAccountId` (só na transferência), `categoryId` (só em receita e despesa), `amount` (string decimal maior que zero), `date` (opcional; padrão: hoje no fuso do tenant; nunca no futuro), `description` (até 255), `paymentMethod` (opcional), `notes` (opcional, até 1000). Responde 201 com a movimentação |
| `GET /api/v1/transactions/{id}` | Uma movimentação |
| `PUT /api/v1/transactions/{id}` | Substitui todos os campos do corpo de criação. 409 se cancelada ou se envolver conta arquivada |
| `POST /api/v1/transactions/{id}/cancel` | Cancela. Corpo: `reason` (obrigatório, até 255). Responde 200 com a movimentação. 409 se já cancelada ou se envolver conta arquivada |

Resposta da movimentação: `id`, `type`, `status` (`POSTED`, `CANCELED`), `accountId`, `destinationAccountId`, `categoryId`, `amount`, `date`, `description`, `paymentMethod`, `notes`, `canceledAt`, `cancelReason`. Contas e categorias vêm só pelo id; o frontend mostra nome, ícone e cor a partir das listas de contas e categorias que já carrega, que incluem as arquivadas.

Resposta da lista: `items`, `page`, `size`, `totalItems`, `totalPages` e `totals`, com `income` e `expense`: a soma das receitas e das despesas não canceladas que atendem aos filtros, em todas as páginas.

Erros: id inexistente ou de outro tenant no caminho → 404 (RN-62). Conta ou categoria do corpo inexistente, de outro tenant, arquivada ou de tipo errado → 400 com o erro no campo (`accountId`, `destinationAccountId`, `categoryId`). Data no futuro → 400 no campo `date`. Mudar o tipo de uma categoria em uso → 409 com o erro no campo `type`.

**Auditoria (RN-70):** criar, editar e cancelar movimentações geram um registro em `audit_logs` com o usuário. A edição guarda os valores antes e depois; o cancelamento guarda o motivo.

#### Ajuste: saldo inicial como movimentação (pedido do usuário em 2026-12-07)

Testando a fase 2 no navegador, o usuário notou que o saldo da conta somava um valor que não aparecia na lista de movimentações: o saldo inicial, guardado no cadastro da conta. Ele escolheu o caminho em que o saldo inicial sai da conta e vira uma movimentação de tipo próprio, **Saldo inicial** (`OPENING_BALANCE`), que não é receita nem despesa. A regra da data continua (RN-03): o que for lançado antes do saldo inicial é histórico e não muda o saldo atual.

**Banco:** duas migrações.
- A primeira aceita o tipo `OPENING_BALANCE` em `transactions`. O valor pode ser zero ou negativo, não há categoria, destino nem meio de pagamento, e cada conta tem no máximo um saldo inicial não cancelado (índice único parcial). Ver `database.md` §3.4.
- A segunda transforma o saldo inicial de cada conta existente numa movimentação "Saldo inicial", com o mesmo valor e a mesma data e com o dono do espaço como autor. Depois remove `initial_balance` e `initial_balance_date` de `financial_accounts`.

**Telas**

| Rota | Mudança |
|---|---|
| `/contas/nova` | Só nome e tipo. Ao salvar, abre o saldo inicial da conta nova |
| `/contas/:id` | Nome e tipo. Um bloco "Saldo inicial" mostra o valor e a data, com o link "Ver saldo inicial". Se a conta não tem saldo inicial, mostra o link "Informar saldo inicial" |
| `/movimentacoes/nova?tipo=OPENING_BALANCE&conta=…` | Formulário próprio, com título "Saldo inicial". Campos: a conta (fixa), valor, opção "Saldo negativo", data ("Saldo em", padrão: hoje, nunca no futuro, com a explicação de que o que vier antes fica no histórico) e observações. O link "Agora não" volta para as contas. Se a conta já tem saldo inicial, mostra o link para ele em vez do formulário |
| `/movimentacoes/:id` | Para um saldo inicial, o mesmo formulário próprio, para editar e cancelar como as outras movimentações |
| `/movimentacoes` | O saldo inicial aparece como uma linha própria, com o valor sem a cor e o sinal de receita ou despesa (negativo com "−"). Fica fora de Receitas, Despesas e Resultado. O filtro "Tipo" ganha "Saldo inicial" |

**Fluxos**

- Cada conta tem no máximo um saldo inicial não cancelado. Para corrigir, edita-se o que existe; ou cancela-se e informa-se outro.
- O saldo inicial não muda de tipo nem de conta, e nenhuma outra movimentação vira saldo inicial.
- Sem saldo inicial, o saldo da conta soma todas as movimentações dela.
- Data no futuro, conta arquivada, cancelamento e auditoria seguem as regras das outras movimentações.
- Conta com saldo inicial, mesmo cancelado, não pode ser excluída, só arquivada (RN-01). Para tirar de vista uma conta criada por engano, cancela-se o saldo inicial e arquiva-se a conta.

**Endpoints**

- `POST` e `PUT /api/v1/accounts`: o corpo tem só `name` e `type`. Na resposta da conta, `initialBalance` e `initialBalanceDate` dão lugar a `openingBalance`: `{ transactionId, amount, date }`, ou `null` sem saldo inicial.
- `POST /api/v1/transactions` com `type` = `OPENING_BALANCE`: `accountId`, `amount` (string decimal; pode ser zero ou negativo), `date` (opcional) e `notes` (opcional). `description` não é exigida, e a gravada é sempre "Saldo inicial". `destinationAccountId`, `categoryId` ou `paymentMethod` preenchidos → 400 no campo. `PUT` segue as mesmas regras.
- Um segundo saldo inicial na mesma conta → 409 "Saldo inicial já informado". Mudar o tipo ou a conta de um saldo inicial, ou transformar outra movimentação em saldo inicial → 400 no campo (`type` ou `accountId`).
- A lista aceita `type=OPENING_BALANCE`. Os totais (`income`, `expense`) não somam saldos iniciais.

### 10.4 Fase 3 — Lançamentos previstos (alinhada em 2026-12-07)

**Banco:** uma migração cria `scheduled_entries` e `payment_allocations` como em `database.md` §3.4, só com o que esta fase usa:
- sem `recurrence_rule_id`, `recurrence_date`, `installment_id` e `invoice_id`, que entram nas fases 4 e 5 junto com as tabelas a que apontam;
- `source_type` aceita só `MANUAL` por enquanto.

RLS forçado nas duas. O papel da aplicação não recebe `DELETE` em `scheduled_entries`: lançamento previsto não é apagado, só cancelado. Em `payment_allocations` recebe só `SELECT` e `INSERT`, porque alocação é imutável (§5).

**Telas**

| Rota | Conteúdo |
|---|---|
| `/previstos` | **"A pagar e receber".** Abas "A pagar" e "A receber" (`?direcao=IN` abre a segunda). Filtro de situação: "Em aberto" (padrão: pendentes, parciais e atrasados), "Atrasados", "Quitados" e "Cancelados". Em aberto e atrasados vêm por vencimento, o mais antigo primeiro; quitados e cancelados, o mais recente primeiro. Cada linha: descrição, categoria (ícone na cor dela), vencimento, valor, quanto falta e a etiqueta da situação (Pendente, Parcial, Atrasado em vermelho, Pago ou Recebido, Cancelado). No topo, o total em aberto e o total atrasado da aba. As linhas em aberto têm caixa de seleção para "Pagar selecionados" ("Receber selecionados"). Botão "Novo a pagar" ("Novo a receber"). Carrega 50 por vez, com "Carregar mais" |
| `/previstos/novo?direcao=OUT` | No topo, a direção: A pagar ou A receber. Campos: descrição, valor, vencimento (pode estar no passado: conta que já chegou atrasada), categoria do tipo da direção (RN-18), conta prevista (opcional), data de emissão (opcional) e observações |
| `/previstos/:id` | O mesmo formulário para editar, enquanto não estiver quitado nem cancelado (RN-14; a direção não muda). Abaixo, as quitações: data, conta e valor (principal, juros e desconto), com link para a movimentação, mais o total quitado e o restante. Botões "Registrar pagamento" ("Registrar recebimento") e "Cancelar lançamento", com motivo (RN-13). Quitado ou cancelado: só leitura |
| `/previstos/quitar?ids=…` | Registra a quitação de um ou mais lançamentos da mesma direção (RN-15). Campos: conta (padrão: a prevista, se ativa), data (padrão: hoje; nunca no futuro), meio de pagamento, descrição (padrão: a do lançamento; com vários, "Pagamento de N lançamentos" ou "Recebimento de N lançamentos") e observações. Para cada lançamento: o valor a quitar (padrão: o restante) e, recolhidos em "Juros ou desconto", os dois campos. A tela mostra o total em dinheiro |
| `/movimentacoes/:id` | Uma quitação mostra os lançamentos que quitou, com links. Só descrição, data, meio de pagamento e observações mudam (RN-09). Cancelar a quitação reabre os lançamentos (RN-16) |
| `/movimentacoes/nova` | **Sugestão (RN-19):** ao lançar receita ou despesa, se houver lançamento em aberto da mesma direção com o mesmo valor restante e vencimento a até 7 dias da data, aparece "É o pagamento de 'Aluguel' (vence 05/12)?" ("É o recebimento de…"). "Sim, quitar" transforma o lançamento em quitação, e a categoria sai do formulário. "Não" segue como movimentação comum. Com mais de um parecido, a pessoa escolhe qual |

O menu lateral ganha "A pagar e receber". Sem conexão, os botões que alteram dados ficam desabilitados (§8).

**Fluxos**

- **Cadastrar:** valor maior que zero. Categoria ativa do tipo da direção (RN-18); conta prevista, se houver, ativa. Cadastrar não muda saldo nenhum (RN-10).
- **Situação:**
  - a gravada (`PENDING`, `PARTIALLY_PAID`, `PAID`) é recalculada na mesma transação sempre que uma quitação entra ou é cancelada, ou que o valor do lançamento muda (RN-11);
  - "Atrasado" é calculado na leitura, com o "hoje" do fuso do espaço (RN-12);
  - na tela, `PAID` aparece como "Pago" na aba A pagar e "Recebido" na aba A receber (§4.4).
- **Editar (RN-14):** só enquanto não estiver quitado nem cancelado. O valor não fica abaixo do já quitado; se ficar igual, o lançamento passa a quitado.
- **Cancelar (RN-13):** exige motivo. Quitado não cancela; cancela-se a quitação antes. As quitações que já existem continuam valendo.
- **Quitar (RN-15):**
  - tudo numa transação de banco; os lançamentos são travados em ordem de id, e depois a conta;
  - só lançamentos em aberto e todos da mesma direção, e a soma das quitações de um lançamento nunca passa do valor dele;
  - juros ≥ 0 e 0 ≤ desconto < valor quitado;
  - cria uma despesa (a pagar) ou receita (a receber) sem categoria, no valor de Σ (valor + juros − desconto);
  - a conta precisa estar ativa.
- **Cancelar a quitação (RN-16):** é cancelar a movimentação. As alocações ficam gravadas mas deixam de contar, e a situação dos lançamentos é recalculada.
- **Movimentação comum já lançada** não vira quitação depois. Cancela-se e registra-se a quitação.
- **Lista de movimentações:**
  - a quitação mostra a categoria e a descrição do lançamento que quitou; com vários, "N lançamentos";
  - com filtro de categoria, aparece a quitação que quitou algum lançamento dessa categoria, e os totais contam só a parte dessa categoria (RN-17).
- **Conta e categoria do lançamento:**
  - uma conta ou categoria usada por lançamento previsto não pode ser excluída, só arquivada (RN-01, RN-02);
  - o tipo dessa categoria não muda;
  - arquivar a conta ou a categoria de um lançamento em aberto é permitido, e a edição pode mantê-las;
  - conta e categoria arquivadas não são oferecidas para escolha.

**Endpoints** (todos exigem `X-Tenant-Id`)

| Método e rota | Função |
|---|---|
| `GET /api/v1/scheduled-entries` | Lista paginada. Parâmetros: `direction` (`OUT` ou `IN`, obrigatório), `situation` (`OPEN` (padrão), `OVERDUE`, `PAID`, `CANCELED`), `from` e `to` (vencimento), `categoryId`, `accountId`, `page` (padrão 0) e `size` (padrão 50, máximo 100). A ordem segue a da tela. Traz os totais da direção: `open` e `overdue` (soma do que falta) |
| `POST /api/v1/scheduled-entries` | Cria. Corpo: `direction`, `description` (até 255), `amount`, `dueDate`, `issueDate` (opcional), `categoryId`, `accountId` (opcional), `notes` (opcional, até 1000). Responde 201 |
| `GET /api/v1/scheduled-entries/{id}` | Um lançamento, com as quitações |
| `PUT /api/v1/scheduled-entries/{id}` | Substitui os campos do corpo de criação. Mudar `direction` → 400 no campo. 409 se quitado ou cancelado |
| `POST /api/v1/scheduled-entries/{id}/cancel` | Cancela. Corpo: `reason` (obrigatório, até 255). 409 se quitado ou já cancelado |
| `GET /api/v1/scheduled-entries/matches` | Sugestão da RN-19. Parâmetros: `direction`, `amount`, `date`. Lançamentos em aberto com esse restante e vencimento a até 7 dias da data |
| `POST /api/v1/settlements` | Registra quitação. Corpo: `accountId`, `date` (opcional; padrão: hoje), `description`, `paymentMethod` (opcional), `notes` (opcional) e `allocations`: lista de `{ scheduledEntryId, amount, interestAmount, discountAmount }` (juros e desconto opcionais, padrão zero). Responde 201 com a movimentação criada |

**Respostas e erros**

- Resposta do lançamento: `id`, `direction`, `status` (a situação efetiva, com `OVERDUE`), `description`, `amount`, `paidAmount`, `remainingAmount`, `issueDate`, `dueDate`, `categoryId`, `accountId`, `notes`, `canceledAt` e `cancelReason`. O `GET` de um lançamento acrescenta `settlements`: data, conta, valores e situação de cada quitação.
- A resposta da movimentação ganha `allocations`, vazia quando não é quitação.
- 404: id inexistente ou de outro tenant (RN-62).
- 400 com erro no campo: dados inválidos; conta ou categoria inexistente, arquivada ou de tipo errado; direções misturadas; lançamento fora de aberto na quitação; soma acima do valor do lançamento; desconto maior ou igual ao valor quitado.
- 409: editar ou cancelar um lançamento quitado ou cancelado.

**Auditoria (RN-70):** criar, editar e cancelar lançamentos previstos geram registro com o usuário. A quitação é auditada como a criação da movimentação, com as alocações nos valores; cancelar a quitação é o cancelamento da movimentação.

**Fica para outras fases:** recorrências e parcelas (fase 4), fatura do cartão (fase 5), agenda por data e saldo projetado (fase 6).

### 10.5 Fase 4 — Recorrências e parcelamentos (alinhada em 2026-12-08)

**Banco:** uma migração cria `recurrence_rules`, `installment_plans` e `installments` como em `database.md` §3.5, sem as colunas das fases seguintes (`transaction_id` da compra no cartão, `loan_contract_id`).
- Em `scheduled_entries` entram `recurrence_rule_id`, `recurrence_date` e `installment_id`, com os CHECKs e as unicidades de §3.4. `source_type` passa a aceitar `RECURRENCE` e `INSTALLMENT`; em `installment_plans`, só `MANUAL`.
- RLS forçado nas três tabelas novas. `installments` só recebe `SELECT` e `INSERT`, porque o cronograma original nunca muda. Nenhuma das três recebe `DELETE`: regra e parcelamento são encerrados ou cancelados, nunca excluídos.

**Telas**

| Rota | Conteúdo |
|---|---|
| `/previstos` | Ganha no topo a navegação "Lançamentos · Recorrências · Parcelamentos". O lançamento gerado por uma recorrência mostra um ícone de repetição; a parcela já traz "(k/N)" na descrição (RN-34) |
| `/previstos/recorrencias` | As regras: descrição, direção, valor, a agenda em palavras ("Todo mês, dia 5", "A cada 2 semanas") e a próxima ocorrência. As encerradas ficam numa seção recolhida. Botão "Nova recorrência" |
| `/previstos/recorrencias/nova` | Direção (A pagar / A receber), descrição, valor, categoria do tipo da direção, conta prevista (opcional), frequência (diária, semanal, mensal ou anual) com "a cada N", início (padrão: hoje) e fim (opcional). Uma frase resume a agenda e mostra as próximas 3 datas. Com o início no passado, um aviso explica que as ocorrências anteriores a hoje não são geradas (RN-20) |
| `/previstos/recorrencias/:id` | Edita descrição, valor, categoria, conta prevista e fim; direção, frequência, intervalo e início aparecem só para leitura (RN-25). Ao salvar uma mudança, a opção "Aplicar também aos lançamentos pendentes a partir de hoje". Ao antecipar o fim, a opção "Cancelar os lançamentos pendentes depois do novo fim" (RN-26). Lista dos lançamentos gerados, com link. Botão "Encerrar recorrência", com a mesma opção de cancelar os pendentes |
| `/previstos/parcelamentos` | Os parcelamentos: descrição, total, "k de N quitadas", próximo vencimento e a situação (Ativo, Concluído, Cancelado). Botão "Novo parcelamento" |
| `/previstos/parcelamentos/novo` | Descrição, "Valor total" ou "Valor da parcela" (a pessoa escolhe qual informa; RN-31), número de parcelas (1 a 480), primeiro vencimento, categoria de despesa e conta prevista (opcional). Antes de salvar, a prévia das parcelas com valor e vencimento (RN-32, RN-33) |
| `/previstos/parcelamentos/:id` | O plano e a tabela das parcelas: número, vencimento e valor contratados e, quando mudaram no lançamento, os vigentes (RN-30), com a situação e o link de cada uma. Botão "Cancelar parcelamento", com motivo (RN-35) |
| `/previstos/:id` | O lançamento gerado mostra de onde veio, com link: "Gerado pela recorrência {descrição}" ou "Parcela k de N de {descrição}" |

**Fluxos**

- **Geração (RN-20 a RN-24):**
  - gera os lançamentos com vencimento até hoje + 60 dias, no fuso do espaço, ao criar ou alterar a regra e num job diário às 03:00 de Campo Grande;
  - nada anterior ao dia em que a regra foi criada;
  - cada ocorrência é gerada uma vez só, mesmo que depois seja cancelada (unicidade `(recurrence_rule_id, recurrence_date)`);
  - o job processa cada espaço ativo na própria transação; a falha de um vai para o log e não para os outros.
- **Datas (RN-21):** soma de dias e semanas; mês e ano no mesmo dia, com o último dia do mês quando o dia não existe (31 → 30/04; 29/02 → 28/02).
- **Alterar a regra (RN-25):**
  - só descrição, valor, categoria, conta prevista e fim mudam; vale para as próximas ocorrências;
  - com a opção marcada, a mudança vale também para os lançamentos já gerados que estão pendentes, sem quitação e com vencimento a partir de hoje.
- **Encerrar ou antecipar o fim (RN-26):**
  - a geração para e a próxima ocorrência é recalculada;
  - os lançamentos pendentes, sem quitação e fora da vigência são cancelados ("Recorrência encerrada") ou mantidos, como a pessoa escolher.
- **Lançamento gerado:** edita, quita e cancela como os outros (RN-14, RN-27). Mudar o vencimento não mexe na regra.
- **Parcelamento (RN-30 a RN-37):**
  - cria o plano, as parcelas e um lançamento a pagar por parcela numa transação só;
  - os centavos do arredondamento vão para a 1ª parcela, e a descrição de cada lançamento é "{descrição} (k/N)";
  - o cronograma original nunca muda; o lançamento pode ser editado (renegociação, outra data);
  - cancelar exige motivo e cancela os lançamentos ainda sem quitação ("Parcelamento cancelado: {motivo}"); os quitados ou parcialmente quitados ficam;
  - parcelamento é sempre a pagar.
- **Uso de conta e categoria:** regras e parcelamentos também contam como uso. O tipo da categoria não muda, e a conta ou a categoria não pode ser excluída, só arquivada.

**Endpoints** (todos exigem `X-Tenant-Id`)

| Método e rota | Função |
|---|---|
| `GET /api/v1/recurrences` | As regras do espaço, as ativas primeiro, por próxima ocorrência |
| `POST /api/v1/recurrences` | Cria e já gera as ocorrências do horizonte. Corpo: `direction`, `description`, `amount`, `categoryId`, `accountId` (opcional), `frequency` (`DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`), `intervalCount` (1 a 99, padrão 1), `startDate`, `endDate` (opcional) |
| `GET /api/v1/recurrences/{id}` | A regra, com os lançamentos gerados |
| `PUT /api/v1/recurrences/{id}` | Altera `description`, `amount`, `categoryId`, `accountId` e `endDate`, com as opções `applyToPending` e `cancelPendingAfterEnd`. Direção, frequência, intervalo ou início diferentes → 400 no campo. 409 se encerrada |
| `POST /api/v1/recurrences/{id}/end` | Encerra a regra. Corpo: `cancelPending` |
| `GET /api/v1/installment-plans` | Os parcelamentos, do mais recente para o mais antigo |
| `POST /api/v1/installment-plans` | Cria. Corpo: `description`, `totalAmount` ou `installmentAmount` (exatamente um), `installmentCount`, `firstDueDate`, `categoryId`, `accountId` (opcional) |
| `GET /api/v1/installment-plans/{id}` | O plano, com as parcelas e o lançamento de cada uma |
| `POST /api/v1/installment-plans/{id}/cancel` | Cancela. Corpo: `reason`. 409 se já cancelado |

**Respostas:**
- **Regra:** `id`, `direction`, `description`, `amount`, `categoryId`, `accountId`, `frequency`, `intervalCount`, `startDate`, `endDate`, `nextOccurrence` e `active`; no `GET` de uma, `entries`.
- **Parcelamento:** `id`, `description`, `totalAmount`, `installmentCount`, `firstDueDate`, `categoryId`, `accountId`, `status` (`ACTIVE`, `FINISHED`, `CANCELED`; concluído é calculado), `paidCount`, `nextDueDate`, `cancelReason`. No `GET` de um, `installments`, cada parcela com `number`, `amount`, `dueDate` e o lançamento (`id`, `amount`, `dueDate`, `status`).
- **Lançamento previsto:** ganha `sourceType`, `recurrenceRuleId`, `installmentPlanId` e `installmentNumber`.

**Erros:**
- 404: id inexistente ou de outro tenant.
- 400 no campo:
  - fim antes do início, intervalo fora de 1 a 99, parcelas fora de 1 a 480;
  - valor da parcela menor que R$ 0,01;
  - os mesmos erros de categoria e conta dos lançamentos.
- 409: alterar regra encerrada, cancelar parcelamento já cancelado.

**Auditoria (RN-70):**
- A regra registra `RECURRENCE_RULE` (`CREATE`, `UPDATE`, `END`), e o parcelamento registra `INSTALLMENT_PLAN` (`CREATE`, `CANCEL`), sempre com o usuário.
- Os lançamentos cancelados em lote, ao encerrar a regra ou cancelar o parcelamento, registram cada um o próprio `CANCEL`, com o mesmo usuário.

**Fica para outras fases:** parcelamento no cartão (fase 5), agenda e saldo projetado (fase 6), empréstimos (depois do MVP).

### 10.6 Fase 5 — Cartão de crédito básico (alinhada em 2026-12-08)

**Banco:** uma migração, como em `database.md` §3.8, sem as colunas das fases seguintes:
- `financial_accounts.account_type` passa a aceitar `CREDIT_CARD`.
- Cria `credit_cards`, `invoices` e `invoice_items`, com RLS forçado e FKs compostas.
  - `invoice_items` só recebe `SELECT` e `INSERT`: o item da compra cancelada fica gravado e deixa de contar.
  - Nenhuma das três recebe `DELETE`.
- `installment_plans` ganha `transaction_id` (a compra; FK composta, única) e passa a aceitar `source_type = 'CREDIT_CARD'`, com `(source_type = 'CREDIT_CARD') = (transaction_id IS NOT NULL)`.
- `scheduled_entries` ganha `invoice_id` (FK composta, única), e `source_type` passa a aceitar `INVOICE`. O CHECK da fase 3 que obrigava a categoria vira `(source_type = 'INVOICE') = (category_id IS NULL)`, e a fatura é sempre a pagar.

**Telas**

| Rota | Conteúdo |
|---|---|
| `/contas` | Ganha, abaixo das contas, a seção "Cartões de crédito". Cada cartão mostra nome, bandeira, a fatura atual ("R$ 1.240,00 · fecha 03/01") e o disponível ("R$ 3.760,00 de R$ 5.000,00"). Botão "Novo cartão". O "Saldo total" continua só com as contas que não são cartão (§12 item 26) |
| `/cartoes/novo` | Nome, bandeira, limite, dia de fechamento e dia de vencimento (1 a 31). Uma linha mostra a próxima fatura: "Fatura de janeiro: fecha 03/01, vence 10/01" |
| `/cartoes/:id` | O cartão: limite usado e disponível; a fatura aberta em destaque (total, fechamento, vencimento, botão "Nova compra"); a lista de faturas, das futuras às antigas, com a situação e "Pagar fatura" nas que têm restante. Botões "Editar cartão" e "Arquivar" |
| `/cartoes/:id/editar` | O mesmo formulário. Mudar os dias vale só para as faturas criadas depois |
| `/cartoes/:id/faturas/:mes` | Uma fatura (`:mes` = aaaa-mm): fechamento, vencimento, situação, total, pago e restante. Os itens: data, descrição, categoria, "parcela 2 de 10" e valor, com link para a compra. Botão "Pagar fatura" |
| `/movimentacoes/nova` | Despesa numa conta de cartão é uma compra. Aparecem o campo "Parcelas" (1 a 48) e a linha "Cai na fatura de março (vence 10/03)"; parcelada, "Da fatura de março à de dezembro". O meio de pagamento some, porque é o cartão |
| `/movimentacoes/:id` | A compra no cartão mostra as faturas em que caiu, com link. Mudam só descrição, categoria e observações |
| `/previstos` | A fatura aparece em "A pagar" como "Fatura Nubank — março/2027", sem categoria e com link para a fatura. Não é editada nem cancelada à mão |
| `/previstos/quitar?ids=…` | Para a fatura: conta que paga (só as que não são cartão), data, valor (padrão: o restante), descrição e observações. Sem juros e desconto |

**Esboços** (360 px; no desktop, a mesma ordem numa coluna de até 960 px, e a lista de faturas ganha colunas)

```
Cartões de crédito                [Novo cartão]
┌──────────────────────────────────────────┐
│ ▣ Nubank · Mastercard                    │
│ Fatura atual  R$ 1.240,00 · fecha 03/01  │
│ Disponível    R$ 3.760,00 de R$ 5.000,00 │
│ ███████████░░░░░░░░░░░░░░░░░░░░          │
└──────────────────────────────────────────┘

Nubank                    [Editar] [Arquivar]
┌ Fatura de janeiro · Aberta ──────────────┐
│ R$ 1.240,00                              │
│ Fecha 03/01 · vence 10/01                │
│ [Nova compra]          [Ver fatura]      │
└──────────────────────────────────────────┘
Faturas
 fevereiro/2027   R$ 410,00     Aberta
 dezembro/2026    R$ 980,00     Fechada  [Pagar]
 novembro/2026    R$ 1.102,30   Paga

Nova despesa
Conta [Nubank (cartão) ▾]
Valor [1.200,00]   Parcelas [10]
Cai nas faturas de janeiro a outubro: 10x de R$ 120,00
```

**Fluxos**

- **Cartão (RN-90):**
  - criar grava a conta `CREDIT_CARD` e o cartão numa transação só; o nome é o da conta, único entre as contas;
  - limite maior ou igual a zero;
  - cartão não tem saldo inicial: as compras de antes do app entram como compras, com a data delas;
  - arquivar e reativar são os da conta: só com o saldo zero, isto é, tudo pago (RN-01).
- **Compra (RN-91, RN-93, RN-95):**
  - é uma despesa na conta do cartão, pelo total, na data da compra, com categoria; a data no futuro continua proibida (§12 item 4);
  - à vista: um item na fatura cujo fechamento é depois da data da compra (a compra no dia do fechamento vai para a seguinte);
  - parcelada: um plano `CREDIT_CARD` com N parcelas (centavos na 1ª, RN-32) e um item por parcela, a parcela k k−1 faturas depois da primeira;
  - a fatura é criada quando chega o primeiro item, junto com o lançamento a pagar dela.
- **Datas da fatura (RN-92):** vence no `due_day` do mês de referência e fecha no `closing_day` do mesmo mês, se for antes do vencimento, ou do mês anterior; dia inexistente vira o último do mês.
- **Total e lançamento da fatura (RN-94):**
  - o total é recalculado na mesma transação de cada compra ou cancelamento;
  - o lançamento acompanha o total e a situação é recalculada (RN-11);
  - total zero sem nada pago cancela o lançamento ("Fatura sem lançamentos"), que é reaberto se chegar um item.
- **Pagar a fatura (RN-96):**
  - transferência da conta que paga para a conta do cartão, alocada ao lançamento da fatura (a quitação da fase 3);
  - pagamento parcial deixa a fatura parcial, e o restante continua nela (sem rotativo);
  - cancelar o pagamento reabre a fatura (RN-16).
- **Recusas (RN-97):** compra com item que cairia numa fatura já paga; cancelamento que deixaria uma fatura abaixo do que já foi pago nela. A mensagem diz qual fatura.
- **Cancelar a compra (RN-98):** os itens deixam de contar, o plano de parcelas é cancelado e os totais são recalculados.
- **Situação da fatura (RN-99):** calculada com o "hoje" do espaço:
  - "Aberta" até o fechamento;
  - depois, "Fechada", "Parcial" ou "Paga", conforme o lançamento;
  - "Atrasada" quando venceu com restante.
- **Limite:** disponível = limite + saldo da conta do cartão (negativo quando há dívida). Compra acima do disponível é aceita, com aviso na tela.
- **O cartão no resto do app:**
  - receita, transferência e saldo inicial não aceitam conta de cartão; o dinheiro só entra no cartão por "Pagar fatura" (estorno, cashback e saque ficam para depois do MVP);
  - em Movimentações, a compra é despesa no mês da compra, e o pagamento da fatura é transferência, fora de receitas e despesas;
  - "Cartão de crédito" continua fora dos meios de pagamento das outras contas (§12 item 40).

**Endpoints** (todos exigem `X-Tenant-Id`)

| Método e rota | Função |
|---|---|
| `GET /api/v1/credit-cards` | Os cartões ativos e arquivados, com o disponível e a fatura atual |
| `POST /api/v1/credit-cards` | Cria a conta e o cartão. Corpo: `name`, `brand`, `creditLimit`, `closingDay`, `dueDay`. Responde 201 |
| `GET /api/v1/credit-cards/{id}` | O cartão, com as faturas |
| `PUT /api/v1/credit-cards/{id}` | Altera nome, bandeira, limite e dias |
| `GET /api/v1/credit-cards/{id}/invoices/{month}` | Uma fatura (`month` = aaaa-mm), com os itens |
| `POST /api/v1/transactions` | A compra: `type` `EXPENSE` com `accountId` de cartão e `installmentCount` opcional (1 a 48; padrão 1) |
| `POST /api/v1/settlements` | Pagar a fatura: o mesmo corpo da quitação; com o lançamento da fatura, a movimentação criada é a transferência |

Arquivar e reativar usam os endpoints da conta (`/api/v1/accounts/{accountId}/archive` e `/reactivate`).

**Respostas:**
- **Cartão:** `id`, `accountId`, `name`, `brand`, `creditLimit`, `available`, `closingDay`, `dueDay`, `active` e `currentInvoice`. O `GET` de um acrescenta `invoices`.
- **Fatura:** `month`, `closingDate`, `dueDate`, `totalAmount`, `paidAmount`, `remainingAmount`, `status` (`OPEN`, `CLOSED`, `PARTIALLY_PAID`, `PAID`, `OVERDUE`) e `entryId`. Uma fatura traz `items`: `transactionId`, `date`, `description`, `categoryId`, `installmentNumber`, `installmentCount`, `amount` e `canceled`.
- **Movimentação:** a compra no cartão ganha `installmentCount`, `creditCardId` e `invoices` (os meses em que caiu, "aaaa-mm"). Nas outras movimentações, os dois primeiros são nulos e a lista é vazia.
- **Lançamento previsto:** ganha `invoiceId` e `creditCardId`.

**Erros:**
- 400 no campo:
  - dia de fechamento ou vencimento fora de 1 a 31; limite negativo; nome repetido;
  - parcelas fora de 1 a 48, ou parcelas numa conta que não é cartão;
  - item que cairia numa fatura paga;
  - receita, transferência ou saldo inicial com conta de cartão;
  - na edição da compra no cartão: valor, data, conta ou parcelas diferentes;
  - na quitação: fatura misturada com outros lançamentos, conta de cartão pagando, juros ou desconto na fatura.
- 409: cancelar a compra que deixaria uma fatura abaixo do pago; editar ou cancelar o lançamento da fatura.

**Auditoria (RN-70):**
- O cartão registra `CREDIT_CARD` (`CREATE`, `UPDATE`).
- A compra é o `CREATE` da movimentação, com as parcelas e os meses das faturas nos valores.
- Fatura, item e lançamento da fatura são derivados e não são auditados.

**Fica para outras fases:** total das faturas em aberto no dashboard e a fatura na agenda (fase 6); importação de extrato do cartão (RN-51, fora do MVP); rotativo, juros, estorno, cashback, saque, cartão adicional e virada de fatura antecipada (pós-MVP).

### 10.7 Fase 6 — Dashboard e agenda (alinhada em 2026-12-09, aprovação delegada pelo usuário; revisar no PR)

**Banco:** nenhuma tabela nova. Tudo é calculado a partir de contas, movimentações, lançamentos previstos e faturas (docs/database.md §6).

**Telas**

| Rota | Conteúdo |
|---|---|
| `/` (Visão geral) | O dashboard (RN-40). Detalhes abaixo da tabela |
| `/previstos/agenda` | A agenda (RN-41), como quarta aba de "A pagar e receber" ("Lançamentos · Recorrências · Parcelamentos · Agenda"). Detalhes abaixo da tabela |

A **visão geral** mostra, de cima para baixo:
- "Olá, {nome}", o mês atual e os atalhos "Nova despesa", "Nova receita" e "Transferir";
- quatro cartões: "Saldo nas contas", "Faturas em aberto", "Receitas do mês" e "Despesas do mês";
- a faixa de atrasados, só quando há algum: "3 atrasados · R$ 450,00 a pagar · R$ 200,00 a receber", com link para a lista;
- o bloco "Próximos dias", com a pagar e a receber em 7 e em 30 dias, e "Saldo previsto em 31/12";
- "Fluxo dos últimos 6 meses": barras de receitas e despesas por mês;
- "Despesas do mês por categoria": barras horizontais, as 6 maiores e "Outras";
- "Próximos lançamentos": os 5 em aberto de vencimento mais próximo, com link para a agenda;
- as contas ativas, como hoje.

A **agenda** tem:
- o mês com setas "‹ ›" e um calendário de 7 colunas;
- em cada dia, marcas de a pagar, a receber e atrasado; no desktop, até 2 lançamentos com valor, e "+N";
- abaixo, o dia escolhido: "Saldo previsto no fim do dia" (de hoje em diante) e os lançamentos do dia, cada um com "Pagar" ou "Receber" se está em aberto e link para o lançamento ou a fatura;
- o dia aberto ao entrar: hoje, se é o mês atual; senão, o primeiro dia com lançamento.

**Esboços** (360 px; no desktop, os cartões ficam em 4 colunas, os blocos em 2 colunas e o calendário mostra os lançamentos dentro dos dias)

```
Olá, Ana                      dezembro de 2026
[Nova despesa] [Nova receita] [Transferir]
┌───────────────┐ ┌───────────────┐
│ Saldo nas     │ │ Faturas em    │
│ contas        │ │ aberto        │
│ R$ 3.240,00   │ │ R$ 1.240,00   │
└───────────────┘ └───────────────┘
┌───────────────┐ ┌───────────────┐
│ Receitas mês  │ │ Despesas mês  │
│ R$ 5.200,00   │ │ R$ 2.980,45   │
└───────────────┘ └───────────────┘
⚠ 2 atrasados · R$ 450,00 a pagar
Próximos dias          7 dias     30 dias
 A pagar           R$ 620,00  R$ 2.310,00
 A receber             —      R$ 5.200,00
 Saldo previsto em 31/12      R$ 6.130,00
Fluxo dos últimos 6 meses
 ▇▅  ▇▆  ▆▇  ▇▅  ▇▆  ▇▃
 jul ago set out nov dez   ■ receitas ■ despesas
Despesas do mês por categoria
 Moradia      ███████████  R$ 1.500,00
 Alimentação  █████        R$   640,30

Agenda        ‹ dezembro de 2026 ›
 D  S  T  Q  Q  S  S
       1  2  3  4  5
 6  7  8 [9]10 11 12      • a pagar  • a receber
         •  ••
Quarta, 9 de dezembro
Saldo previsto no fim do dia: R$ 3.240,00
 Internet           R$ 119,90   [Pagar]
 Fatura Nubank      R$ 1.240,00 [Pagar]
```

**Cálculos**

- **Cartões (RN-40):**
  - o saldo nas contas soma as contas ativas que não são cartão (§12 item 26);
  - as faturas em aberto somam o restante dos lançamentos de fatura em aberto, inclusive os atrasados;
  - receitas e despesas do mês são os totais de Movimentações para o mês atual: a quitação conta, a transferência e o pagamento de fatura não contam, e a compra no cartão é despesa no mês da compra.
- **Atrasados:** lançamentos em aberto vencidos antes de hoje, com quantidade e restante, separados em a pagar e a receber.
- **Próximos dias:** restante dos lançamentos em aberto que vencem de hoje até hoje + 7, e de hoje até hoje + 30. Os atrasados ficam de fora, porque já aparecem na faixa.
- **Saldo previsto (RN-42):** saldo nas contas + Σ restante a receber em aberto com vencimento ≤ D − Σ restante a pagar em aberto com vencimento ≤ D. Os atrasados entram; as faturas entram como a pagar. No dashboard, D é o último dia do mês; na agenda, cada dia de hoje em diante.
- **Despesas por categoria (RN-17):**
  - despesas do mês, não canceladas;
  - a quitação entra repartida pelas categorias dos lançamentos que quitou, com o valor em dinheiro (valor + juros − desconto);
  - a compra no cartão entra pela categoria dela;
  - em ordem decrescente.
- **Fluxo:** receitas e despesas de cada um dos últimos 6 meses, incluindo o atual, do mais antigo ao mais novo.
- **Próximos lançamentos:** os 5 lançamentos em aberto, a pagar e a receber, com o vencimento mais próximo, atrasados primeiro.
- **"Hoje"** é o do fuso do espaço (RN-80).

**Endpoints** (todos exigem `X-Tenant-Id`)

| Método e rota | Função |
|---|---|
| `GET /api/v1/dashboard` | Os números da visão geral do mês atual |
| `GET /api/v1/agenda?month=aaaa-mm` | Os lançamentos do mês (sem os cancelados), por vencimento, e o saldo previsto de cada dia de hoje em diante dentro do mês. Sem `month`, é o mês atual |

**Respostas:**
- **Dashboard:**
  - `month`, `today`, `balance`, `openInvoices`, `income` e `expense`;
  - `overdue` (`payable` e `receivable`, cada um com `count` e `amount`);
  - `next7` e `next30` (`payable` e `receivable`);
  - `projectedDate` e `projectedBalance`;
  - `expensesByCategory` (`categoryId` e `amount`);
  - `monthlyFlow` (`month`, `income` e `expense`);
  - `upcoming` (lançamentos, como em `/scheduled-entries`).
- **Agenda:** `month`, `today`, `entries` (lançamentos) e `projection` (`date` e `balance`).

**Erros:** `month` inválido dá 400 no campo `month` ("Use o formato aaaa-mm.").

**Auditoria:** nada é gravado, então não há auditoria.

**Fica para outras fases:** escolher o mês do dashboard; gráfico de saldo previsto em linha; despesas do cartão por fatura (pós-MVP).

### 10.8 Repaginada visual (alinhada em 2026-12-09, aprovação delegada pelo usuário; revisar no PR)

**Base:** as referências que o usuário enviou, em [`docs/imagens-exemplo/referencias-ui/`](imagens-exemplo/referencias-ui/README.md). É uma etapa só de frontend, antes da importação: não há tabela nem endpoint novo. A marca e as cores do app continuam, porque as referências mostram a direção e não são para copiar.

**O que muda**

| Parte | Mudança |
|---|---|
| Tema | Claro e escuro, com as mesmas variáveis de cor. Por padrão segue o tema do aparelho; a chave "Tema: Sistema · Claro · Escuro" fica no menu e é lembrada no aparelho. O escuro tem superfícies grafite, texto claro e o verde da marca mais aceso. As cores dos gráficos são validadas para daltonismo também no fundo escuro |
| Navegação no celular | Sai a faixa de abas do topo. Entra um **menu inferior flutuante** com "Início", "Movimentações", o botão **"+"** no centro (nova movimentação), "A pagar" e "Contas". O topo mostra a marca, o espaço e um botão "Mais", que abre Categorias, Tema e Sair |
| Navegação no desktop | O menu lateral ganha ícones, Categorias e a chave de tema no rodapé |
| Visão geral | **No formato do Wise** (`03-wise-estatisticas-claro-escuro.jpg`, pedido do usuário): título, a data e o botão "+ Nova movimentação", e uma grade de **6 cartões grandes** (3 colunas no desktop, 1 no celular), cada um com uma ideia só e um número grande. (1) **Despesas do mês**, cartão de destaque na cor de acento: rosca por categoria com o total no centro, legenda das 3 maiores e a variação; (2) **Saldo nas contas**: número grande com os centavos apagados, "Previsto em 31/12" e o link "Ver contas"; (3) **Próximos dias**, cartão claro no tema escuro (e escuro no claro): pílulas "7 dias" e "30 dias", a pagar e a receber no período, os atrasados em vermelho e o link para a agenda; (4) **Receitas do mês**: número grande, variação e linha fina dos 6 meses; (5) **Faturas em aberto**, com cara de cartão de crédito: total e "Pagar" na fatura mais próxima; (6) **Fluxo dos últimos 6 meses**: barras de receitas e despesas, o mês atual destacado e o resultado do mês num balão. Saem da visão geral a lista de próximos lançamentos (está na agenda) e a lista de contas (está em Contas) |
| Seções e filtros | A navegação de "A pagar e receber" e as abas de direção viram **pílulas** |
| Acabamento | Cartões mais arredondados (16 px) e com mais respiro; títulos de página maiores no celular |

**Esboços** (desktop; no celular os 6 cartões ficam um embaixo do outro, na mesma ordem)

```
┌ G Gestor Pessoal ┐  Olá, Ana                                    [+ Nova movimentação]
│ (AS) Ana Souza   │  Finanças de Ana · janeiro de 2027
│                  │  ┌ Saldo nas contas ↗┐ ┌▓ Despesas do mês ▓┐ ┌ Próximos dias (inv.) ↗┐
│ ◉ Visão geral    │  │ R$ 5.720,00       │ │ ↓ 86% vs dez       │ │ [7 dias] 30 dias       │
│ ○ Movimentações  │  │                   │ │    ◯ R$ 580,00     │ │ R$ 100,00 │ R$ 0,00    │
│ ○ A pagar        │  │ Previsto 31/01    │ │ ● Moradia     34%  │ │ a pagar   │ a receber  │
│ ○ Contas         │  │ R$ 5.440,00       │ │ ● Outras      66%  │ │ ⚠ 2 atrasados · R$ 180 │
│ ○ Categorias     │  └───────────────────┘ └────────────────────┘ └────────────────────────┘
│                  │  ┌ Receitas do mês ──┐ ┌▣ Faturas em aberto─┐ ┌ Fluxo 6 meses ─────────┐
│ Tema: Sist|Cl|Esc│  │ R$ 5.000,00       │ │ R$ 300,00          │ │            [+R$ 4.420] │
│ [Sair]           │  │ ↓ 19% vs dez  ╱╲╱●│ │ Fatura Nubank [Pagar]│ │ ▂▃ ▂▃ ▂▃ ▂▃ ▂▃ ██      │
```

**Regras de tela**

- **Variação contra o mês anterior:** (atual − anterior) ÷ anterior, arredondada para o inteiro, a partir do fluxo de 6 meses que o dashboard já devolve. Sem valor no mês anterior, não aparece. Para receitas, subir é bom (verde); para despesas, subir é ruim (terracota). O selo tem seta e texto, nunca só cor.
- **"+" no centro** (celular) e **"+ Nova movimentação"** (desktop): abrem a nova movimentação (despesa).
- **Rosca por categoria:** as 3 maiores com a cor da categoria, e o resto como "Outras", em cinza; a porcentagem é sobre o total de despesas do mês.
- **Faturas em aberto:** mostra a fatura em aberto de vencimento mais próximo (o "Pagar" leva à quitação dela) e o total de todas.
- **Menu "Mais":**
  - fecha com Esc e com toque fora;
  - o foco vai para o primeiro item ao abrir e volta para o botão ao fechar.
- **Menu inferior:**
  - tem `aria-current` no item atual e área de toque de pelo menos 44 px;
  - respeita a área segura do aparelho (`env(safe-area-inset-bottom)`);
  - o conteúdo ganha espaço embaixo para não ficar atrás dele.

**Fica para depois:** orçamento mensal ("falta gastar") e seletor de período no dashboard; o "+" com escolha de tipo.

### 10.9 Fase 7 — Importação de extrato (alinhada em 2026-12-09, aprovação delegada pelo usuário; revisar no PR)

**O que entra:** o extrato do banco em CSV ou XLSX vira movimentações em 3 passos: arquivo, colunas e revisão. Na revisão, cada linha pode virar receita, despesa, transferência entre contas próprias ou a quitação de um lançamento previsto (RN-50 a RN-59).

**Telas**

| Tela | Rota | Conteúdo |
|---|---|---|
| Importar extrato (passo 1) | `/movimentacoes/importar` | A conta do extrato (só `BANK`, `WALLET` e `CASH` ativas) e o arquivo (CSV ou XLSX, até 5 MB). Link para "Importações anteriores" |
| Colunas (passo 2) | `/movimentacoes/importar/:id/colunas` | Prévia das 5 primeiras linhas em tabela (rola para o lado no celular). A caixa "A primeira linha é o cabeçalho" e as escolhas de Data, Descrição e Valor ("uma coluna com sinal" ou "débito e crédito separados"), já preenchidas pela sugestão |
| Revisão (passo 3) | `/movimentacoes/importar/:id` | O resumo em pílulas ("38 para importar · 3 ignoradas · 2 já importadas · 1 com erro"), que também filtra a lista. Cada linha mostra data, descrição, valor com sinal, o tipo e o que o tipo pede (categoria, a outra conta ou o lançamento previsto), "Ignorar" e os avisos ("Possível duplicata", "Já importada", os erros). A barra fixa embaixo tem "Importar 38 movimentações". Depois de confirmada, a tela vira o recibo, só de leitura |
| Importações anteriores | `/movimentacoes/importacoes` | Os lotes, dos mais novos aos mais antigos: arquivo, conta, data, situação e contagens. Os em revisão continuam de onde pararam |

A entrada é o botão "Importar extrato" em Movimentações. O passo a passo ("1 Arquivo · 2 Colunas · 3 Revisão") aparece no topo das três telas.

**Esboços** (celular; no desktop a revisão vira tabela com as mesmas colunas)

```
┌ Importar extrato ────────────┐  ┌ Revisão ─────────────────────┐
│ ① Arquivo ─ ② Colunas ─ ③ Rev│  │ ①─②─③ Revisão                │
│ Conta  [Banco do Brasil   ▾] │  │ (38 para importar)(3 ignor.) │
│ Arquivo [Escolher arquivo]   │  │ (2 já importadas)(1 com erro)│
│  CSV ou XLSX, até 5 MB       │  │ ┌──────────────────────────┐ │
│ [Enviar]                     │  │ │ 08/12 Mercado Extra −R$ 312,45│
│ Importações anteriores →     │  │ │ [Despesa ▾] [Alimentação ▾]  │
└──────────────────────────────┘  │ │                 ☐ Ignorar │ │
┌ Colunas ─────────────────────┐  │ ├──────────────────────────┤ │
│ ☑ A primeira linha é o cabeç.│  │ │ 05/12 Salário  +R$ 5.200,00 │
│ │Data │Histórico│Valor │…    │  │ │ [Quitação ▾] [Salário 05/12▾]│
│ │08/12│Mercado  │-312,4│     │  │ ├──────────────────────────┤ │
│ Data       [Data       ▾]    │  │ │ ⚠ Possível duplicata  Ignorada│
│ Descrição  [Histórico  ▾]    │  │ └──────────────────────────┘ │
│ Valor (•) uma coluna com sinal│  │ [ Importar 38 movimentações ]│
│       ( ) débito e crédito   │  └──────────────────────────────┘
│ [Valor ▾]       [Continuar]  │
└──────────────────────────────┘
```

**Endpoints** (todos com `X-Tenant-Id`)

| Método e rota | O que faz |
|---|---|
| `GET /api/v1/imports` | Lotes, dos mais novos aos mais antigos (sem as linhas) |
| `POST /api/v1/imports` (multipart: `file`, `accountId`) | Lê o arquivo e cria o lote `PROCESSING` com as colunas, a prévia e a sugestão de mapeamento → 201. 413 acima de 5 MB; 400 formato desconhecido, mais de 5.000 linhas, arquivo vazio ou conta inválida; 409 com o mesmo arquivo para a mesma conta (RN-53) |
| `GET /api/v1/imports/{id}` | O lote com a prévia ou, depois do mapeamento, com as linhas |
| `PUT /api/v1/imports/{id}/mapping` | `{ hasHeader, dateColumn, descriptionColumn, amountColumn \| debitColumn + creditColumn }`: interpreta as linhas, valida, marca repetidas e possíveis duplicatas e sugere tipo, categoria e quitação → `READY`. Pode ser refeito enquanto o lote está `READY`; as linhas são refeitas |
| `PATCH /api/v1/imports/{id}/rows/{rowId}` | `{ rowType, categoryId, counterpartAccountId, scheduledEntryId, description, ignored, applyToSimilar }`. Com `applyToSimilar`, o tipo e a categoria valem para as linhas válidas de mesma descrição normalizada e mesma direção |
| `POST /api/v1/imports/{id}/confirm` | Cria tudo numa transação (RN-57) → `CONFIRMED`. 400 lista as linhas incompletas ou recusadas (`rows[n]`), e nada é gravado |
| `POST /api/v1/imports/{id}/cancel` | `PROCESSING` ou `READY` → `CANCELED` |

**Regras de tela e de negócio desta fase**
- **Datas aceitas:** `dd/MM/aaaa`, `dd/MM/aa`, `aaaa-MM-dd`, `dd-MM-aaaa` e a data de célula do XLSX.
- **Valores aceitos:**
  - `1.234,56`, `-1.234,56`, `1234.56`, `R$ 1.234,56` e `(1.234,56)`, que é negativo;
  - com `.` e `,` juntos, o último separador é o decimal;
  - só com `.`, ele é decimal, a não ser que venham exatamente 3 dígitos depois dele (`1.234` = mil duzentos e trinta e quatro).
- **Colunas de débito e crédito:** a que estiver preenchida dá a direção, e o sinal é ignorado.
- **Como o arquivo mostra os gastos** (na coluna única com sinal; decisão 164, corrigido em 2026-12-10):
  - No **extrato da conta**, o gasto vem negativo. É a regra de sempre.
  - Na **fatura do cartão** (a do Nubank, por exemplo), é o contrário: a compra vem positiva, e o estorno e o "Pagamento recebido", negativos. Antes, esses arquivos entravam todos invertidos (relato do usuário).
  - **Sugestão no envio:** o servidor olha todas as linhas.
    - Primeiro, as descrições de dinheiro que entra ("estorno", "recebido", "salário", "rendimento", "reembolso"…). No extrato elas vêm positivas e na fatura, negativas.
    - Sem essas pistas, a partir de 5 linhas, 80% ou mais positivas é fatura (são as compras).
  - **No passo 2:** a pessoa confirma ou troca a escolha ("Gasto com sinal de menos (−), como no extrato da conta" ou "Gasto positivo, como na fatura do cartão").
  - **Coluna "Entra como" na prévia:** vem primeiro, para ficar à vista no celular, e diz se cada linha vai entrar como despesa ou receita com as escolhas de agora. Ao lado da escolha, um resumo ("Na prévia: 2 despesas e 2 receitas") muda na hora ao trocar.
  - **Na API:** o mapeamento leva `positiveIsOut`, que é sempre falso com débito e crédito separados.
- **Sugestão de mapeamento:** pelo nome da coluna, sem acento e em minúsculas.
  - data: `data`, `date`, `dt`;
  - descrição: `descricao`, `historico`, `lancamento`, `detalhes`, `memo`, `estabelecimento`;
  - valor: `valor`, `amount`, `quantia`;
  - débito: `debito`, `saida`;
  - crédito: `credito`, `entrada`.
- **Tipo sugerido:**
  - a direção dá o tipo: `OUT` é despesa e `IN` é receita;
  - **quitação** quando existe **um único** lançamento previsto aberto da mesma direção, com restante igual ao valor e vencimento até 7 dias antes ou depois da data da linha;
  - cada lançamento é sugerido a uma linha só, na ordem do arquivo.
- **Categoria sugerida:**
  - a da movimentação mais recente do mesmo tipo com a mesma descrição normalizada;
  - sem histórico, "Outras despesas" ou "Outras receitas", se ainda estiverem ativas;
  - se não estiverem, a linha pede a categoria.
- **Possível duplicata (RN-55):** a linha entra **ignorada**, com o aviso, e pode ser reativada.
- **Já importada (RN-54):** fica `DUPLICATE`, sem opção de importar.
- **Transferência:** a outra conta não pode ser a do extrato nem um cartão; o pagamento da fatura é a quitação do lançamento da fatura.
- **Quitação:** principal = menor valor entre a linha e o restante, e o que exceder vira juros (RN-52a). Só aceita lançamentos `PENDING`/`PARTIALLY_PAID` da mesma direção.
- **Movimentação importada (RN-59):** valor, data, tipo e contas ficam travados na edição, com o aviso "Veio de um extrato: valor, data, tipo e conta não mudam". A API recusa a troca com 400.

### 10.10 Fase 8 — PWA e deploy (alinhada em 2026-12-09, aprovação delegada pelo usuário; revisar no PR)

**O que entra:** o app instala na tela inicial do celular, avisa quando há versão nova, respeita a área segura do iPhone, e o deploy da prévia passa a ter testes automáticos antes de publicar, contêineres endurecidos e volta de versão. **Backup fica de fora:** o usuário decidiu em 2026-12-09 deixar o banco só na VPS, sem backup, por enquanto (decisão 109).

**Instalar o app**

| Onde | Quando aparece | O que faz |
|---|---|---|
| "Mais" (celular) e rodapé do menu lateral (desktop) | O navegador oferece a instalação (Chrome, Edge, Samsung Internet) ou é iPhone/iPad | "Instalar app". No Android e no desktop, abre o pedido de instalação do navegador. No iPhone/iPad, mostra o passo a passo: "Toque em Compartilhar e depois em Adicionar à Tela de Início" |
| — | Já instalado (aberto como app) ou navegador sem instalação | Nada |

Atalhos no ícone do app (tocar e segurar): "Lançar despesa", "Lançar receita" e "Importar extrato".

**Versão nova:** o app confere se há versão nova a cada hora e quando volta para a tela. Havendo, aparece no topo "Versão nova do app disponível." com o botão "Atualizar", que recarrega já na versão nova. Não recarrega sozinho.

**Esboços**

```
Celular — "Mais"                   Desktop — rodapé do menu lateral
┌──────────────────────────────┐   ┌──────────────────────┐
│ Mais                      ✕  │   │ (BB) Bruno Brito     │
│ ▣ Categorias                 │   │ Tema [Sis][Cla][Esc] │
│ Tema [Sistema][Claro][Escuro]│   │ ⤓ Instalar app       │
│ ⤓ Instalar app               │   │ ⎋ Sair               │
│ ⎋ Sair                       │   └──────────────────────┘
└──────────────────────────────┘
iPhone, depois de tocar em "Instalar app":
│ ⤓ Instalar app               │
│   Para instalar, toque em    │
│   Compartilhar e depois em   │
│   "Adicionar à Tela de       │
│   Início".                   │

Topo de qualquer tela, com versão nova (celular e desktop):
┌──────────────────────────────────────────────┐
│ Versão nova do app disponível.   [Atualizar] │
└──────────────────────────────────────────────┘
```

**Ajustes mobile**

- `viewport-fit=cover`: o menu inferior e o "+" ficam acima da barra de gestos do iPhone quando o app está instalado.
- Campos de seleção e texto longo com fonte de 16 px: o iPhone não dá zoom ao tocar.
- A cor da barra do sistema acompanha o tema escolhido (fundo claro ou escuro).
- Nome curto "Gestor" na tela inicial do iPhone.

**Deploy (prévia na VPS)**

- A infraestrutura (Dockerfiles, nginx, Compose da VPS, workflows) passa a viver nos branches das fases e vai para o `main` com a revisão. Desde a integração ao `main` (2026-12-09), o push no `main` dispara a publicação.
- **Testes automáticos** (GitHub Actions) em todo push e PR: backend (`./mvnw verify` contra um PostgreSQL 18 de serviço) e frontend (lint, testes, build).
- **Publicação** (push no `main`): testes → imagens marcadas com o commit (`sha-xxxxxxx`) → teste de fumaça (sobe banco, backend e web com o Compose da VPS, cria uma conta e confere `/`, o manifesto, a API e os cabeçalhos) → só então a marca `latest` passa para a versão nova.
- **Voltar versão:** `GESTOR_TAG=sha-xxxxxxx` no `.env` do projeto na VPS e atualizar.
- **Contêineres:**
  - nginx sem root (porta 8080), sistema de arquivos só leitura;
  - backend com sistema de arquivos só leitura e `/tmp` em memória, `healthcheck` em `/actuator/health` (não exposto pelo nginx); o web só sobe com o backend saudável;
  - todos com `no-new-privileges`, sem capabilities extras e logs limitados a 3 arquivos de 10 MB, para não encher o disco da VPS dividida.
- **nginx:** `Content-Security-Policy` (só a própria origem), `Strict-Transport-Security`, `Permissions-Policy`, gzip e sem versão no cabeçalho `Server`.

**Fica de fora:** backup (decisão do usuário) e envio de e-mail de "Esqueci a senha" (precisa de um servidor SMTP do usuário). O domínio próprio entrou depois, em 2026-12-10: https://gestor.brunobrito.tech, com o endereço do sslip.io ainda respondendo.

### 10.11 Paleta do Wise (pedida pelo usuário em 2026-12-09; revisar no PR)

**O que muda:** só as cores. A disposição, os componentes e os textos continuam os de §10.8. A paleta vem da referência `03-wise-estatisticas-claro-escuro.jpg`: cinza-carvão neutro, um único acento em amarelo pastel e um cartão claro em cinza. O verde da marca sai.

| Papel | Escuro (como no Wise) | Claro (adaptado) |
|---|---|---|
| Fundo | `#252429` | `#efeff1` |
| Cartão | `#37363c` | `#ffffff` |
| Borda | `#4a4950` | `#e1e1e5` |
| Texto | `#f7f7f8` | `#1c1b20` |
| Texto apagado | `#a3a2aa` | `#66656d` |
| Acento (botões, "+", pílula marcada, cartão de destaque, logo) | `#fdf27a`, texto `#1c1b20` | `#fdf27a`, texto `#1c1b20` |
| Tinta de destaque (links, seleção, bordas marcadas, foco) | `#fdf27a` | `#1c1b20` |
| Fundo da seleção suave | `#403d2c` | `#f8f3c6` |
| Cartão invertido ("Próximos dias") | `#dcdcdc` | `#252429` |
| Cartão de fatura | carvão em degradê `#55545c` → `#2e2d33` | carvão em degradê `#3d3c43` → `#1c1b20` |
| Receitas / despesas nos gráficos | `#9790ee` / `#e57a5f` | `#6c63d9` / `#d0644a` |
| Valor positivo / negativo (texto) | `#74c69d` / `#f08a70` | `#2e7d5b` / `#b94a32` |

- O amarelo é o mesmo nos dois temas e sempre leva texto escuro.
- No claro, o amarelo não serve como cor de texto (contraste 1,2:1). Por isso a paleta separa:
  - o **acento**, que é preenchimento: amarelo nos dois temas;
  - a **tinta**, que é texto e borda: amarelo no escuro e carvão no claro.
- **Ícone do app e logo:** quadrado amarelo com o "G" em carvão.
- **Login:** o painel da marca fica amarelo.
- **Barra do sistema:** acompanha o fundo (`#efeff1` ou `#252429`).

### 10.12 Fase 9 — Cartão avançado (alinhada em 2026-12-10, aprovação delegada pelo usuário; revisar no PR)

**O que entra:** estorno de compra, encargos lançados numa fatura escolhida, rotativo ("levar o restante para a próxima fatura") e o resumo da fatura por categoria. Fica de fora: cartão adicional, antecipação de parcelas, saque, cashback automático e importação da fatura do cartão.

**Estorno (RN-110 a RN-113)**
- Na compra no cartão (`/movimentacoes/:id`), o botão "Estornar" abre valor (padrão: o que falta estornar), data (padrão: hoje) e descrição (padrão: "Estorno: {descrição da compra}").
- O estorno é uma movimentação nova, do tipo `REFUND`, na conta do cartão e com a categoria da compra. Ele soma ao saldo do cartão, diminuindo a dívida, e desconta o gasto da categoria no mês da data do estorno.
- Vira um item negativo na fatura em que cairia uma compra naquela data (RN-93), ou na primeira seguinte sem pagamento. Se o estorno passar das compras, a fatura fica com crédito, e o crédito pode ser levado para a seguinte.
- Pode ser parcial e mais de um, até o valor da compra. Cancelar o estorno devolve o valor à fatura. A compra com estorno ativo não pode ser cancelada.

**Encargo (RN-114)**
- Na fatura, "Lançar encargo" abre descrição (ex.: "Anuidade", "IOF", "Juros"), valor, categoria (sugestão: "Impostos e taxas") e data.
- O encargo é uma despesa no cartão que entra **na fatura escolhida**, e não pela regra da data. Não entra em fatura paga.

**Rotativo (RN-115 e RN-116)**
- Na fatura fechada com saldo (restante a pagar ou crédito), o botão "Levar o saldo para a próxima fatura" abre juros e IOF (opcionais, só quando há restante a pagar).
- O saldo sai desta fatura e entra na seguinte, como um par de itens "Saldo da fatura de março" (−X nesta e +X na próxima; com crédito, ao contrário). Não é gasto novo e não vira movimentação.
- A fatura atual fica paga (ou, sem pagamento, com o lançamento cancelado). Os juros e o IOF viram encargos na fatura seguinte.

**Resumo por categoria:** na tela da fatura, as categorias com o total de cada uma, em barras horizontais, com estornos e encargos no lugar certo.

**Esboço da fatura** (360 px; no desktop, a mesma coluna de até 960 px)

```
Fatura de março · Nubank                 [Pagar fatura]
Fechou 03/03 · vence 10/03 · Paga em parte
Total R$ 1.240,00   Pago R$ 800,00   Restante R$ 440,00
[Levar o saldo para a próxima fatura] [Lançar encargo]

Por categoria
Alimentação  ██████████████   R$ 620,00
Transporte   ██████           R$ 280,00
Impostos     ██               R$  40,00

Itens
02/02 Mercado Extra           Alimentação   R$ 312,45
05/02 Estorno: Uber           Transporte   −R$  28,90
10/02 Saldo da fatura de fev.               R$ 200,00
12/02 Anuidade                Impostos      R$  40,00
```

**API**
- `POST /api/v1/transactions/{id}/refunds` `{amount, date, description}` → a movimentação de estorno (201).
- `POST /api/v1/credit-cards/{id}/invoices/{month}/charges` `{description, amount, categoryId, date}` → a fatura (201).
- `POST /api/v1/credit-cards/{id}/invoices/{month}/carry-over` `{interest, iof}` → a fatura (200).
- A fatura com itens ganha, em cada item, `kind` (`PURCHASE`, `REFUND`, `CHARGE`, `CARRYOVER`), a descrição e a categoria, e o bloco `byCategory`.

### 10.13 Fase 10 — Empréstimos e financiamentos (alinhada em 2026-12-10, aprovação delegada pelo usuário; revisar no PR)

**O que entra:** o contrato do empréstimo ou financiamento gera as parcelas a pagar com o cronograma (Price, SAC ou parcela informada). O dinheiro recebido entra na conta sem contar como receita, e a tela do contrato mostra o saldo devedor (RN-100 a RN-106).

**Telas** (uma aba nova, "Empréstimos", em "A pagar e receber")

| Rota | Conteúdo |
|---|---|
| `/previstos/emprestimos` | Os contratos: nome, credor, saldo devedor, parcelas pagas/total e a próxima parcela. Botão "Novo empréstimo" |
| `/previstos/emprestimos/novo` | Nome, credor (opcional), valor recebido, sistema (Price, SAC ou parcela informada), taxa ao mês (Price e SAC) ou valor da parcela (parcela informada), número de parcelas, primeiro vencimento, categoria (sugestão: "Contas e serviços") e a conta que recebeu o dinheiro (opcional). A prévia mostra a primeira e a última parcela, o total a pagar e o total de juros |
| `/previstos/emprestimos/:id` | Saldo devedor em destaque; pago e total; o cronograma (nº, vencimento, parcela, juros, amortização e situação), com link para o lançamento de cada parcela. Botão "Cancelar contrato" |

**Esboço do contrato** (360 px; no desktop, o cronograma vira tabela)

```
Financiamento do carro · Banco X
Saldo devedor            R$ 31.420,77
Pago 12 de 48 · R$ 11.904,00 de R$ 47.616,00
Juros no contrato R$ 7.616,00 · Price 1,49% a.m.
[Cancelar contrato]

Cronograma
13  10/02/2027  R$ 992,00  juros R$ 468,17  amort. R$ 523,83  A pagar
14  10/03/2027  R$ 992,00  juros R$ 460,37  amort. R$ 531,63  A pagar
```

**API:** `GET/POST /api/v1/loans`, `GET /api/v1/loans/{id}` (com o cronograma) e `POST /api/v1/loans/{id}/cancel`. Para a prévia do formulário, `POST /api/v1/loans/preview` devolve o cronograma sem gravar.

### 10.14 Fase 11 — Compartilhamento do espaço (alinhada em 2026-12-10, aprovação delegada pelo usuário; revisar no PR)

**O que entra:** convidar outra pessoa por e-mail para o espaço financeiro, com papel de administrador ou membro, e gerenciar quem tem acesso (RN-120 a RN-125). Todos os membros veem e lançam tudo do espaço; o RLS já isola por espaço, e a auditoria registra quem fez o quê.

**Telas**

| Rota | Conteúdo |
|---|---|
| `/compartilhar` ("Compartilhar" no menu lateral e no "Mais") | As pessoas do espaço: nome, e-mail, papel ("Dono", "Administrador", "Membro") e "Você" na própria linha. Para dono e administradores: "Convidar" (e-mail e papel), os convites pendentes com "Reenviar" e "Cancelar convite" e "Remover" nas pessoas. O dono troca o papel de quem não é dono. Quem não é dono vê "Sair do espaço" |
| `/convites/:token` | "Fulano convidou você para o espaço X como membro", com "Aceitar convite". Sem login, o link leva ao login ou ao cadastro e volta para cá. Aceito, o espaço vira o ativo |

**Esboço** (360 px; no desktop, a mesma coluna)

```
Compartilhar · Finanças de Ana
Pessoas
(AS) Ana Souza · ana@x.com        Dono · Você
(BR) Bruno Lima · bruno@x.com     [Membro ▾] [Remover]
Convites pendentes
carla@x.com · Membro · vence 17/12  [Reenviar] [Cancelar]
Convidar
E-mail [            ]  Papel [Membro ▾]  [Convidar]
```

**API**
- `GET /api/v1/members`: pessoas e convites pendentes do espaço ativo.
- `POST /api/v1/invitations` `{email, role}`; `POST /api/v1/invitations/{id}/resend`; `POST /api/v1/invitations/{id}/revoke`.
- `PATCH /api/v1/members/{id}` `{role}`; `POST /api/v1/members/{id}/remove`; `POST /api/v1/members/leave`.
- Sem espaço ativo: `GET /api/v1/invitations/by-token/{token}` (dados do convite para quem está logado) e `POST /api/v1/invitations/accept` `{token}`.

### 10.15 Fase 12 — Notificações (alinhada em 2026-12-10, aprovação delegada pelo usuário; revisar no PR)

**O que entra:** avisos de vencimento, resumo periódico da fatura do cartão e alerta de gasto acima do limite, dentro do app e, se a pessoa quiser, num e-mail diário (RN-130 a RN-137). Cada pessoa escolhe o que recebe em cada espaço.

**Tipos**

| Tipo | Quando | Texto (exemplo) | Leva para |
|---|---|---|---|
| `DUE_SOON` | lançamento a pagar pendente vence em N dias (padrão 3) | "Conta de luz vence em 3 dias · R$ 180,00" | `/previstos/{id}` |
| `DUE_TODAY` | vence hoje | "Conta de luz vence hoje · R$ 180,00" | `/previstos/{id}` |
| `OVERDUE` | venceu ontem e segue pendente (uma vez) | "Conta de luz venceu ontem · R$ 180,00" | `/previstos/{id}` |
| `INVOICE_DUE` | fatura do cartão vence em N dias e no dia | "Fatura do Nubank vence em 3 dias · R$ 1.230,00" | `/cartoes/{id}/faturas/{mes}` |
| `INVOICE_SUMMARY` | a cada X dias (padrão 3), para a fatura aberta com valor | "Fatura do Nubank: R$ 1.230,00 até agora · fecha 05/01 · vence 12/01" | `/cartoes/{id}/faturas/{mes}` |
| `SPENDING_LIMIT` | as despesas do mês chegam a 80% e a 100% de um limite (total ou de uma categoria) | "Mercado: R$ 820,00 de R$ 1.000,00 no mês (82%)" | `/movimentacoes?mes=...` |

**Telas**

| Rota | Conteúdo |
|---|---|
| Sino no topo (celular) e "Notificações" no menu lateral, com o número de não lidas | |
| `/notificacoes` | "Novas" e "Anteriores" (últimas 50), cada uma com o texto, a data e o link; tocar marca como lida. "Marcar todas como lidas" |
| `/notificacoes/preferencias` | Vencimentos (liga/desliga, "Avisar com quantos dias de antecedência"), Resumo da fatura (liga/desliga, "A cada quantos dias"), Limites de gasto (liga/desliga e a lista de limites: total do mês e por categoria, com valor), "Receber também por e-mail (um resumo por dia)" |

**API**
- `GET /api/v1/notifications` (últimas 50 e `unreadCount`); `GET /api/v1/notifications/unread-count`.
- `POST /api/v1/notifications/{id}/read`; `POST /api/v1/notifications/read-all`.
- `GET` e `PUT /api/v1/notifications/preferences` (da pessoa no espaço ativo).
- `GET`, `POST`, `PUT /{id}` e `DELETE /{id}` em `/api/v1/spending-limits` (do espaço).

**Job:** todo dia às 08:00 de Campo Grande (`app.notifications.cron`), um espaço por vez, como o das recorrências (RN-24). Para cada pessoa ativa do espaço, gera o que as preferências pedem. Uma chave por aviso (`dedupe_key`) impede repetir. Depois, quem ligou o e-mail recebe um só e-mail com os avisos novos do dia.

### 10.16 Fase 13 — Planos e assinatura (alinhada em 2026-12-10, aprovação delegada pelo usuário; revisar no PR)

**O que entra:** os planos Grátis e Pro, a assinatura do Pro pelo Mercado Pago (cobrança mensal recorrente) e o bloqueio dos recursos Pro no plano Grátis (RN-140 a RN-147).

| Plano | Inclui |
|---|---|
| Grátis | Contas, cartões (compras e faturas), movimentações, categorias, a pagar e receber (previstos, recorrências e parcelamentos), visão geral e agenda |
| Pro | Tudo do Grátis e mais: importar extratos, cartão avançado (estorno, encargo e levar saldo), empréstimos, notificações e compartilhar o espaço |

O preço do Pro e os dias de teste vêm da configuração (`PRO_PRICE`, padrão R$ 19,90 por mês; `TRIAL_DAYS`, padrão 14): mudam sem mexer no código.

**Telas**

| Rota | Conteúdo |
|---|---|
| `/plano` ("Plano" no menu lateral e no "Mais") | O plano atual ("Grátis", "Pro", "Pro · teste até 24/12", "Pro · cortesia", "Pro até 10/02 · cancelado"), o que o Pro inclui e o preço. Para o dono: "Assinar o Pro" (vai ao Mercado Pago) ou "Cancelar assinatura". Os outros veem o plano e "Fale com o dono do espaço" |
| Avisos de recurso Pro | Quem tenta usar um recurso Pro no plano Grátis vê "Este recurso faz parte do plano Pro." com o link "Ver planos" |

**API**
- `GET /api/v1/subscription`: plano em vigor, situação, fim do teste ou do período, preço e se o pagamento está disponível.
- `POST /api/v1/subscription/checkout` (só o dono): cria a assinatura no Mercado Pago e devolve o link de pagamento.
- `POST /api/v1/subscription/cancel` (só o dono): cancela no Mercado Pago; o Pro vale até o fim do período pago.
- `POST /api/v1/webhooks/mercadopago` (público, com a assinatura `x-signature` conferida): atualiza a situação pela consulta à API do Mercado Pago.
- Recurso Pro no Grátis: **402** com `feature`.

### 10.17 Acabamento visual (pedido pelo usuário em 2026-12-10; revisar no PR)

**O que muda:** a apresentação dos componentes, não a identidade. A paleta (§10.11), a disposição (§10.8), os textos, as regras e a API continuam iguais. Referências: Stripe, Linear e Notion (minimalista, sem gradientes nem sombras pesadas).

**Fundação** (`styles/tokens.css`)

| Grupo | Tokens |
|---|---|
| Superfícies de apoio | `--color-border-strong` (borda ao passar o mouse), `--color-surface-hover`, `--color-surface-sunken` (trilhos, campo travado) |
| Foco e seleção | `--color-ring` e `--color-ring-error` (anel de 4 px por fora da borda), `--color-selection` |
| Profundidade | `--shadow-xs` (botões e campos), `--shadow-card` (contorno de 1 px dentro da sombra), `--shadow-raised`, `--shadow-popover` (menus e barras flutuantes) |
| Forma | botões e abas em pílula (`--radius-pill`), campos com `--radius-input` (10 px), cartões com 16 px |
| Movimento | `--ease-out`, `--ease-standard`; `--duration-fast` (120 ms), `--duration-base` (180 ms), `--duration-slow` (280 ms) |
| Tipografia | `--tracking-tight` em títulos e valores grandes; algarismos de largura fixa (`tabular-nums`) em todo o app |

**Componentes**
- **Botões:** pílula de 44 px de altura, com hover, clique (afunda 1 px), foco e desabilitado definidos. Enquanto salva, o botão de ação fica com `aria-busy` e mostra um giro antes do texto.
- **Campos e selects:** borda que firma ao passar o mouse e anel suave no foco. O select usa uma setinha própria, no tom do tema, no lugar da do navegador. A caixa de marcar e a opção única também são próprias, preenchidas com a tinta de destaque.
- **Listas:** a linha inteira acende ao passar o mouse, no lugar do sublinhado. Os selos ("Pendente", "Fechada") são pílulas claras com contorno fino. O tipo da movimentação vira controle segmentado, como a chave de tema.
- **Avisos:** os alertas ganham ícone e entram deslizando de leve. A confirmação na página e o erro de campo também entram assim. "Carregando…" vem com um giro discreto, que só aparece se a espera passar de 150 ms.
- **Menu:** no celular, o topo fica preso no alto e o topo e o menu inferior ficam translúcidos. O painel "Mais" abre com escala. Os itens do menu lateral têm transição.
- **Movimento:** cada tela entra subindo e aparecendo (o ritmo e o degradê estão no §10.18). Os cartões da visão geral entram em cascata, 40 ms um depois do outro. Quem pede "reduzir movimento" no sistema não vê nada disso.
- **Barra de rolagem:** fina, com o polegar no tom do tema.

### 10.18 Troca de tela e decolagem do "+" (pedido pelo usuário em 2026-12-10; revisar no PR)

- **Troca de tela:** mais lenta e com o degradê à vista. A tela sobe 14 px e aparece em 700 ms (`--duration-page`). Ao mesmo tempo, uma borda em degradê de 320 px desce por ela em 900 ms, em ritmo constante, e a revela de cima para baixo. A tela já responde durante a animação.
- **Lançamento novo:** ao salvar uma movimentação nova, a bolinha do "+" decola como se fosse lançada. Vale também para a quitação e o saldo inicial.
  - Ela agacha, estica e sobe acelerando, com um rastro em degradê amarelo e uma onda no ponto de partida. Some perto do alto em 1 s.
  - No celular, sai do "+" do menu, que some e volta crescendo. No desktop, que não tem o "+", sai do botão Salvar.
  - Editar não decola. Quem pede "reduzir movimento" no sistema não vê.
- **Como funciona:** o formulário sai da tela logo depois de salvar, então ele avisa por um evento da janela (`gestor:lancamento`, em `services/launch.ts`). O `AppLayout` desenha a bolinha fora do topo e do menu, por cima dos dois, e a tira depois de 1,1 s.

### 10.19 Barra de status do iPhone (pedido pelo usuário em 2026-12-10; revisar no PR)

- **Problema:** no app instalado, a barra de status (relógio e bateria) ficava branca no tema escuro.
  - Com `apple-mobile-web-app-status-bar-style: default`, o iOS pinta uma barra opaca do sistema e ignora o `theme-color`.
  - No Safari 26, a barra das abas também não usa mais o `theme-color`. Ela pega a cor do elemento fixo no alto da página ou, sem ele, a do fundo.
- **Tema escuro:** a barra fica `black-translucent`, transparente e com o relógio claro, e o topo do app passa por baixo dela. As telas descem a altura do relógio (`env(safe-area-inset-top)`). No login, o relógio fica sobre o fundo do tema, não sobre o amarelo.
- **Tema claro:** continua `default`, com barra clara e relógio escuro.
- **Quando é escolhida:** o `public/tema.js` escolhe o modo da barra antes de o iPhone ler, ao abrir o app. O `services/theme.ts` repete a escolha a cada troca de tema.
- **Safari 26:** o topo do celular tem a cor no próprio elemento (o desfoque continua no `::before`), e a raiz (`html`) tem o fundo do tema. É o que o Safari usa para pintar a barra nas abas.
- **Limite:** o iPhone lê o modo da barra ao abrir o app. Quem troca do escuro para o claro com o app aberto fica com o relógio claro sobre o topo claro até reabrir o app.

### 10.20 Período em "A pagar e receber" (pedido pelo usuário em 2026-12-10)

- **Por quê:** a lista "Em aberto" mostrava tudo, sem limite de data, e a parcela deste mês aparecia junto com a do mês que vem.
- **Controle:** a lista ganha o período "7 dias", "30 dias" (padrão) ou "Tudo", num controle segmentado ao lado da situação. Fica na URL (`periodo=7`, `periodo=tudo`; sem nada = 30 dias), como a aba e a situação.
- **O que entra:** o período vai até hoje + N dias, no fuso do espaço, e não tem início. Os atrasados aparecem sempre.
- **Totais:** os do topo somam só o que está na lista.
- **Situações:** só "Em aberto" tem período. Em "Atrasados" e "Quitados" o controle some.
- **Lista vazia:** mostra "Nada vence nos próximos N dias." e o botão "Ver tudo".
- **Servidor:** nada muda; a lista já aceitava o fim do vencimento (`to`).

### 10.21 Resumo (pedido pelo usuário em 2026-12-10; conteúdo e lugar aprovados por ele)

**Para quê:** ver para onde foi o dinheiro num período escolhido: o mês, a semana ou o dia. A visão geral só mostra o mês atual. O uso é eventual, então a tela fica no menu sem destaque e o app continua rápido no dia a dia.

**Onde:**
- **Rota:** `/resumo`.
- **Menu:** no computador, o item "Resumo" fica no menu lateral, depois de Contas. No celular, fica dentro do "Mais", depois de Categorias.
- **Visão geral:** os cartões "Despesas do mês", "Receitas do mês" e "Fluxo dos últimos 6 meses" ganham a setinha ↗ no canto, como o "Saldo nas contas". Ela leva ao Resumo do mês.

**Tela:**
- **Visão:** Dia | Semana | Mês, num controle segmentado; o padrão é Mês.
  - As setas ‹ › andam um período. A › trava no período de hoje, porque não há futuro.
  - Na URL ficam `visao=dia` ou `visao=semana` (sem nada = mês) e `data=aaaa-mm-dd` (sem nada = hoje, no fuso do espaço).
- **Semana:** vai de segunda a domingo.
- **Números:** "Entrou" e "Saiu" lado a lado, cada um com o selo curto da variação ("↑ 25%") contra o período anterior inteiro. A base vem numa legenda só, embaixo ("Comparado com novembro de 2026", "com a semana anterior" ou "com o dia anterior"), porque "vs semana anterior" em cada selo não cabe em meia tela de celular. "Sobrou" (entrou − saiu) fica embaixo, menor.
- **Gasto por dia** (Mês e Semana): uma barra por dia, na cor das despesas. Tocar ou passar o mouse mostra o dia e o valor; sem toque, mostra o dia de maior gasto. Uma tabela escondida atende o leitor de tela.
- **Dia:** no lugar das barras, aparece a lista das despesas do dia. É a mesma consulta de Movimentações (`/transactions?from&to&type=EXPENSE`).
- **Onde foi o dinheiro:** as categorias da maior para a menor, cada uma com barra na cor dela, valor e porcentagem.
- **Período vazio:** "Nenhum gasto neste período."
- **Disposição:** no celular, os blocos ocupam a largura toda e os números ficam em par. No computador, gráfico e categorias ficam lado a lado.

**Números:** são os mesmos da visão geral e de Movimentações (RN-17, RN-110).
- Entram as receitas e despesas não canceladas, pela data.
- A despesa é líquida dos estornos.
- A quitação entra pelo dinheiro pago, na categoria do lançamento quitado.
- A compra no cartão entra na data da compra.
- Transferência e pagamento de fatura não entram.

**API:** `GET /api/v1/summary?period=DAY|WEEK|MONTH&date=aaaa-mm-dd`. O padrão de `period` é MONTH e o de `date` é hoje no fuso do espaço. Resposta:

```
{ "period": "MONTH", "from": "2027-01-01", "to": "2027-01-31", "today": "2027-01-15",
  "income": "5000.00", "expense": "580.00", "result": "4420.00",
  "previous": { "from": "2026-12-01", "to": "2026-12-31", "income": "0.00", "expense": "0.00" },
  "days": [ { "date": "2027-01-01", "income": "0.00", "expense": "0.00" }, ... ],
  "categories": [ { "categoryId": "…", "amount": "380.00" }, ... ] }
```

- `days` traz todos os dias de `from` a `to`, com zero nos dias sem movimento. No Dia, é um só.
- `categories` traz as despesas por categoria, da maior para a menor, como a visão geral.
- `period` ou `date` inválidos dão 400, com o campo em `errors`.
- Os dados são do espaço ativo (RLS).

### 10.22 Cartões lado a lado (pedido e aprovado pelo usuário em 2026-12-10)

**Por quê:** todas as telas eram "um quadrado em cima do outro". No celular, a visão geral tinha 6 cartões grandes e cerca de 1.860 px de rolagem. O problema não era empilhar: era tudo ter o mesmo tamanho e o mesmo peso. A solução é hierarquia: um destaque, números compactos em pares e gráficos com a largura de que precisam.

**Visão geral:**
- O **Saldo nas contas** fica sozinho no alto. No computador, o previsto vai ao lado do número.
- Logo abaixo vêm os **quatro números em par**: Receitas e Despesas (o que entrou e o que saiu), A pagar e Faturas (o que vem pela frente).
  - No celular, eles ficam 2 a 2; no computador, os quatro numa linha.
  - São cartões compactos, sem o ícone, com títulos curtos ("Receitas", "Despesas", "A pagar", "Faturas"), porque o mês já está no subtítulo da tela.
  - Despesas mostra a categoria de maior gasto ("Mais em Moradia").
  - A pagar mantém o 7/30 dias. O "a receber" fica embaixo do "a pagar", e o aviso de atrasados mostra só a contagem.
  - Faturas mostra a próxima fatura e o "Pagar".
- Por fim, os **gráficos** com a largura que precisam: "Onde foi o dinheiro" (a rosca, que saiu do cartão de Despesas) e o Fluxo dos 6 meses. Ficam lado a lado no computador e com a largura toda no celular, os dois com a setinha para o Resumo.
- As colunas seguem a largura da própria visão geral (container query), não a da janela, porque o menu lateral muda de largura.

**Listas** (Movimentações e A pagar e receber):
- No computador, a lista é a coluna principal. Os totais e os filtros (o mês, a situação, o período) vão numa coluna de 300 px ao lado, presa no alto ao rolar.
- No celular, tudo fica numa coluna. Em Movimentações, os filtros ficam atrás do botão "Filtros", que mostra quantos estão ativos, e a lista sobe para logo depois dos totais.

**Formulários:** continuam numa coluna só, que é o certo para preencher.

### 10.23 Nada fora da margem (pedido pelo usuário em 2026-12-10)

**Por quê:** no iPhone, alguns campos e botões passavam da margem do cartão ou da tela, principalmente o calendário (campo de data).

**Como foi achado:** uma varredura automática abre todas as telas e formulários no WebKit (o motor do Safari), em 390 e 320 px, e no Chromium, em 360 px. Ela mede cada campo e botão contra a área útil do cartão e da tela, e procura texto cortado e faixas que rolam para o lado.

**Correções:**
- **Campo de data:**
  - O problema: com a aparência nativa, o Safari do iOS 26 soma o espaçamento por fora da largura de 100% e impõe uma largura mínima do tamanho da data mais longa (WebKit bug 301648). Isso não aparece no WebKit de teste, só no iPhone.
  - A correção: os campos de data, mês e hora ficam sem a aparência nativa (`appearance: none`). Eles seguem o estilo dos outros campos, o valor fica à esquerda, e o seletor de data do sistema continua abrindo ao tocar.
- **Grupos de campos** (`fieldset`): perdem a moldura padrão do navegador, que aparecia em "Direção" e na quitação, e ganham `min-width: 0`. Por padrão, o fieldset não encolhe abaixo do conteúdo e empurra os campos para fora do cartão.
- **Partes de A pagar e receber** (Lançamentos, Recorrências, Parcelamentos, Empréstimos, Agenda): antes rolavam para o lado e deixavam abas fora da tela. Agora quebram em duas linhas no celular, e cada linha ocupa a largura toda.
- **Tipo da movimentação:** cada opção tem a largura do próprio nome. "Transferência" cabe inteira até em 320 px; antes, as três tinham a mesma largura e ela encostava na borda.
- **Visão geral, cartão A pagar, em 320 px:** "7 dias · 30 dias", "a receber" e o aviso de atrasados encolhem para caber numa linha.
- **Todo campo:** fica com `max-width: 100%`.

**Fica como está:** a prévia do arquivo na importação rola para o lado de propósito. É uma planilha com as colunas do extrato.

## 11. Em aberto

Nada no momento. As duas questões abertas (receitas previstas e cartão no MVP) foram decididas pelo usuário em 2026-12-06 (§4.4 e §4.5). O fuso padrão dos espaços (`America/Campo_Grande`) foi decidido pelo usuário em 2026-12-07 (§10.3).

## 12. Decisões desta proposta (para revisão)

Decisões tomadas ao detalhar o rascunho original. Não foram pedidas explicitamente:

1. Transferência em uma linha só, com origem e destino (§4.2).
2. Correção de lançamento por cancelamento lógico, não por lançamento de estorno (§4.3).
3. `transaction_date` como `DATE`, e não `TIMESTAMP`: extratos só trazem a data, e o relatório mensal não muda por causa do fuso.
4. Movimentação não pode ter data futura: o que é futuro é conta a pagar ou recorrência.
5. Status `OVERDUE` calculado na leitura, não gravado.
6. Juros e desconto registrados no momento do pagamento, por alocação.
7. Categorias padrão copiadas para cada tenant no cadastro, e não compartilhadas globalmente.
8. TypeScript no frontend.
9. Tenant ativo enviado no header `X-Tenant-Id` e validado a cada requisição, e não embutido no token.
10. Verificação de e-mail fora do MVP.
11. UUID v7 gerado pelo banco (`uuidv7()`, nativo do PostgreSQL 18).
12. Valores monetários como string no JSON.
13. Centavos do arredondamento de parcelas ficam na 1ª parcela.
14. Recorrências geradas com 60 dias de antecedência e com suporte a intervalo (a cada 2 meses, por exemplo).
15. Saldo inicial com data de referência: o usuário informa "meu saldo era X em tal data". Movimentações anteriores a essa data viram histórico e não alteram o saldo atual. Assim é possível importar meses passados sem distorcer o saldo (RN-03). No ajuste da fase 2, o saldo inicial virou movimentação, e a regra da data continua (item 47).
16. Conta só pode ser arquivada com saldo zero, para o dinheiro não sumir dos totais (RN-01).
17. Recorrência criada com data de início no passado não gera as ocorrências passadas. A primeira gerada é a primeira a partir do dia da criação (RN-20).
18. Frequência, intervalo e data de início de uma recorrência não mudam depois de criada. Para mudar a agenda, encerra-se a regra e cria-se outra (RN-25).
19. `installments` guarda o cronograma original e imutável; o lançamento previsto (`scheduled_entries`) guarda o valor e o vencimento vigentes, que podem ser renegociados (RN-30).
20. Na importação, cada linha pode virar receita, despesa, transferência entre contas próprias ou quitação de um lançamento previsto já cadastrado (inclusive salário e fatura). Isso evita contar o mesmo dinheiro duas vezes (RN-52a).
21. Tabela `payables` renomeada para `scheduled_entries` ("lançamentos previstos"), com coluna `direction` (§4.4). Os status mantêm os nomes do documento original (`PAID` aparece como "Recebido" quando é a receber).
22. Ao registrar manualmente uma receita ou despesa parecida com um lançamento previsto aberto, a interface sugere quitá-lo (RN-19).
23. Parcelamentos são sempre a pagar no MVP (RN-37).
24. Datas da fatura: vence no `due_day` do mês de referência e fecha no `closing_day` do mesmo mês ou do anterior. Compra no dia do fechamento cai na fatura seguinte (RN-92, RN-93).
25. O valor do lançamento previsto da fatura acompanha sempre o total da fatura. Compras que cairiam em fatura já paga, ou cancelamentos que deixariam a fatura abaixo do valor pago, são recusados (RN-94, RN-97).
26. Saldo total e saldo projetado não somam a conta do cartão: a dívida entra pelas faturas, para não ser contada duas vezes (RN-40, RN-42).
27. Importação no MVP só para contas que não são cartão (RN-51).

Decisões do alinhamento da fase 1 (2026-12-07), tomadas pelo implementador e ainda não revisadas pelo usuário:

28. Conta ou categoria arquivada não pode ser editada: reativar primeiro. Impede que uma conta arquivada volte a ter saldo pela edição do saldo inicial (RN-01).
29. A data do saldo inicial não pode estar no futuro (no fuso do tenant).
30. Arquivar e reativar são idempotentes e só geram auditoria quando mudam algo.
31. Nome de conta repetido é recusado sem diferenciar maiúsculas; nome de categoria, dentro do mesmo tipo (as restrições únicas de `database.md` §3.3).
32. O backend aceita qualquer nome de ícone no formato do Lucide, sem lista fechada; o frontend oferece uma grade curta e mostra um ícone genérico para nomes que não conhece.
33. Alterações concorrentes na mesma conta ou categoria (clique duplo, duas abas) esperam a vez: o backend trava a linha durante editar, arquivar, reativar e excluir.

Decisões do alinhamento da fase 2 (2026-12-07), propostas pelo implementador e aprovadas pelo usuário junto com o alinhamento:

34. Movimentação que envolve uma conta arquivada não pode ser editada nem cancelada; é preciso reativar a conta antes. Senão a conta arquivada voltaria a ter saldo, e o dinheiro sumiria dos totais (RN-01).
35. Categoria arquivada não pode ser escolhida numa movimentação, mas a movimentação que já a usa pode ser editada mantendo-a.
36. Conta ou categoria inválida no corpo (inexistente, de outro tenant, arquivada ou de tipo errado) é erro de validação (400 no campo). O 409 fica para o estado da própria movimentação (cancelada, conta arquivada).
37. A lista tem ordem fixa (data mais recente primeiro) e não aceita `sort` nesta fase. A tela carrega 50 por vez com "Carregar mais", em vez de páginas numeradas, que funciona melhor no celular.
38. A lista devolve os totais de receitas e despesas do filtro inteiro, para o resumo do mês não depender de quantas páginas foram carregadas.
39. A movimentação traz conta e categoria só pelo id; o frontend usa as listas que já carrega.
40. "Cartão de crédito" fica fora dos meios de pagamento na tela até a fase 5, para o gasto no cartão não ser lançado na conta bancária e contado duas vezes. A API aceita o valor, como em `database.md`.
41. Cancelar uma movimentação já cancelada responde 409, e não "sucesso sem efeito": o segundo cancelamento traria outro motivo, que seria perdido em silêncio.
42. O formulário avisa quando a data é anterior ao saldo inicial da conta, porque o saldo não vai mudar e isso parece um erro (RN-03).
43. Atalhos "Nova despesa", "Nova receita" e "Transferir" na visão geral, e "Ver movimentações" na conta, enquanto o dashboard (fase 6) não chega.
44. Lançar numa conta enquanto ela é arquivada: as duas operações esperam a vez, para a conta nunca ficar arquivada com saldo.
45. O banco também exige autor e motivo em toda movimentação cancelada (`database.md` §3.4), além da data já exigida.

Decisões tomadas pelo implementador depois do alinhamento da fase 2, ainda não revisadas pelo usuário:

46. Detecção do fuso. O pedido é do usuário ("detectar o fuso pelo wifi"); os detalhes abaixo são proposta do implementador.
    - **O que vai no cadastro:** o navegador não lê o Wi-Fi, mas informa, sem pedir permissão, o fuso que o sistema do aparelho já acerta pela rede ou pela localização. É esse fuso que vai.
    - **O que é aceito:** só nomes de lugar da base IANA ("Região/Cidade"). Deslocamentos fixos são recusados e viram o padrão: "+03:00", "UTC", "GMT" e os de `Etc/`. Eles não são o fuso de ninguém e não acompanham horário de verão. Navegadores com proteção de privacidade informam "UTC", e o "hoje" dessa pessoa ficaria horas adiantado.
    - **Descartado:** pedir a localização (GPS) e consultar um serviço de fusos, que exigiria permissão e um serviço externo para chegar ao mesmo resultado.
    - **Para depois:** mudar o fuso de um espaço já criado fica para uma tela de configurações futura.

Pedido do usuário depois de testar a fase 2 (2026-12-07):

47. O saldo inicial sai do cadastro da conta e vira uma movimentação de tipo próprio, "Saldo inicial", que aparece na lista e fica fora de receitas e despesas. Logo depois de criar a conta, o app abre o saldo inicial dela, e dá para pular. O usuário escolheu este caminho ("A") entre dois. O outro mantinha o saldo na conta e só o mostrava na lista (§10.3, "Ajuste: saldo inicial como movimentação").

Detalhes do item 47 decididos pelo implementador, ainda não revisados pelo usuário:

48. O valor do saldo inicial pode ser zero. "A conta tinha zero em tal dia" também marca a data a partir da qual o saldo conta, e o que vier antes vira histórico (importação, fase 7). Pode ser negativo, com a opção "Saldo negativo", como era no cadastro da conta.
49. Um saldo inicial não cancelado por conta, que não muda de tipo nem de conta. Assim nunca há dois pontos de partida, nem a dúvida de qual vale.
50. A descrição do saldo inicial é sempre "Saldo inicial"; as observações são livres.
51. Conta com saldo inicial, mesmo cancelado, só pode ser arquivada, não excluída, porque movimentações nunca são apagadas (RN-08). Custo: tirar de vista uma conta criada por engano exige cancelar o saldo inicial e arquivar.
52. A migração transforma o saldo inicial de toda conta existente em movimentação, inclusive os de valor zero, para manter a data a partir da qual o saldo conta. O autor é o dono do espaço, e não há registro de auditoria, porque é uma migração e não uma ação de alguém.
53. Depois de salvar o saldo inicial de uma conta nova, a tela volta para Contas, onde aparece o saldo. Editar ou cancelar um saldo inicial volta para a lista de movimentações, como nas outras.

Decisões do alinhamento da fase 3 (2026-12-07), propostas pelo implementador e aprovadas pelo usuário junto com o alinhamento:

54. Uma tela só para os dois lados, "A pagar e receber" (`/previstos`), com uma aba por direção, como a tabela única de §4.4.
55. Vencimento no passado é aceito no cadastro: a conta que já chegou atrasada também precisa entrar.
56. A lista abre "Em aberto", por vencimento, e não tem navegação por mês nesta fase. A visão por data é a agenda da fase 6.
57. Quitar vários lançamentos de uma vez é pela seleção na lista, sempre dentro de uma aba, para não misturar direções (RN-15).
58. Na quitação, o valor começa no que falta, e juros e desconto ficam recolhidos, porque a maioria das quitações é do valor cheio.
59. A sugestão da RN-19 compara o valor com o que falta do lançamento, e o vencimento com até 7 dias antes ou depois da data da movimentação. Só aparece ao criar, não ao editar.
60. Uma movimentação comum já lançada não vira quitação depois. Para corrigir, cancela-se a movimentação e registra-se a quitação. Ligar depois fica para quando fizer falta.
61. Com filtro de categoria, a lista de movimentações inclui as quitações pela categoria dos lançamentos, e os totais contam só a parte daquela categoria. Assim o pagamento do aluguel aparece em "Moradia" (RN-17).
62. A conta prevista é só sugestão. Arquivar a conta ou a categoria de um lançamento em aberto é permitido, e a edição pode mantê-las, como nas movimentações (item 35).
63. Lançamento previsto não é excluído, só cancelado, como as movimentações.

Decisões do alinhamento da fase 4 (2026-12-08), propostas pelo implementador e aprovadas pelo usuário junto com o alinhamento:

64. Recorrências e parcelamentos ficam dentro de "A pagar e receber", numa navegação de três partes, sem item novo no menu. São todos lançamentos previstos.
65. Frequência diária, semanal, mensal ou anual, com "a cada N" de 1 a 99. A tela descreve a agenda numa frase e mostra as próximas 3 datas, para a pessoa conferir antes de salvar.
66. O horizonte de 60 dias fica fixo, configurável só no servidor.
67. O lançamento gerado pelo job tem como autor quem criou a regra, porque o job não é uma pessoa. A geração não audita cada lançamento: a criação e a alteração da regra já são auditadas.
68. "Encerrar recorrência" desativa a regra a partir de hoje. As opções de aplicar aos pendentes e de cancelar os pendentes vêm desmarcadas.
69. A prévia das parcelas é calculada na tela com as mesmas regras do servidor, e o servidor decide o que é gravado.
70. "Concluído" no parcelamento é calculado: nenhuma parcela em aberto e o plano não cancelado.
71. O salário não tem fluxo próprio: é uma recorrência a receber, mensal.

Decisões do alinhamento da fase 5 (2026-12-08), propostas pelo implementador e aprovadas pelo usuário junto com o alinhamento:

72. Os cartões ficam numa seção própria em Contas e numa página por cartão, sem item novo no menu: o cartão é uma conta (RN-90), e o menu do celular já tem cinco itens.
73. Cartão não tem saldo inicial. Compras de antes de usar o app entram como compras, com a data delas, e caem nas faturas certas.
74. Compra acima do limite disponível é aceita, com aviso na tela: quem recusa é o banco, e o app só registra o que aconteceu.
75. Parcelas de 1 a 48 no cartão.
76. Na compra no cartão, só descrição, categoria e observações mudam. Para mudar valor, data ou parcelas, cancela-se e lança-se de novo, porque os itens já estão distribuídos nas faturas.
77. O lançamento da fatura não é editado nem cancelado à mão: acompanha o total da fatura (RN-94).
78. Pagar a fatura não tem juros nem desconto e não se mistura com outros lançamentos na mesma quitação. Juros e multa cobrados pelo banco entram como uma despesa à parte.
79. Receita, transferência e saldo inicial não usam conta de cartão; o dinheiro só entra no cartão por "Pagar fatura". Estorno, cashback e saque ficam para depois do MVP. Assim a dívida do cartão nunca diverge das faturas.
80. Mudar os dias de fechamento e vencimento vale só para as faturas criadas depois. As que já existem mantêm as datas, para nenhuma compra mudar de fatura sozinha.
81. Situação da fatura na tela: "Aberta" até o fechamento; depois, "Fechada", "Parcial" ou "Paga"; "Atrasada" quando venceu com restante.
82. A fatura no "A pagar" se chama "Fatura {cartão} — {mês}/{ano}".

Decisões do alinhamento da fase 6 (2026-12-09), propostas pelo implementador com aprovação delegada pelo usuário ("pode seguir com todas as fases e fazer o que você acha recomendado"); revisar no PR:

83. A agenda é a quarta aba de "A pagar e receber", e não um item novo no menu: ela mostra os mesmos lançamentos por data, e o menu do celular já tem cinco itens.
84. O dashboard é sempre do mês atual. Escolher outro mês fica para depois; Movimentações já navega por mês.
85. "Próximos 7 e 30 dias" vão de hoje até hoje + 7 e + 30, sem os atrasados, que têm a faixa própria. Assim nenhum valor aparece duas vezes.
86. O saldo previsto do dashboard é o do último dia do mês atual; a agenda mostra o de cada dia, de hoje em diante. Dias passados não têm saldo previsto.
87. Despesas por categoria: as 6 maiores e "Outras". A quitação é repartida pelas categorias dos lançamentos (RN-17), e o pagamento de fatura não conta, porque as compras já contaram.
88. Os gráficos são SVG feitos à mão, sem biblioteca: são poucos (barras do fluxo e barras por categoria), e o app evita bibliotecas de componentes (§8). Cada gráfico tem uma tabela acessível com os mesmos números.
89. No celular, a agenda mostra o calendário com marcas e, abaixo, a lista do dia escolhido. No desktop, os lançamentos aparecem dentro dos dias.
90. "Próximos lançamentos" traz a pagar e a receber juntos, atrasados primeiro, até 5.

Decisões da repaginada visual (2026-12-09), propostas pelo implementador com aprovação delegada pelo usuário; revisar no PR:

91. O tema segue o do aparelho por padrão, com a chave Sistema, Claro ou Escuro no menu: o usuário não respondeu qual seria o padrão, e seguir o aparelho não impõe nenhum dos dois.
92. No celular, o menu inferior tem quatro destinos e o "+" no centro. Categorias vai para o "Mais", porque é a parte menos usada no dia a dia.
93. A variação dos cartões compara com o mês anterior inteiro, mesmo no começo do mês. Comparar com o mesmo pedaço do mês anterior fica para depois.
94. Despesa subindo aparece em terracota e receita subindo em verde; o selo sempre tem seta e texto, nunca só a cor.
95. O mês atual em destaque no fluxo usa as mesmas duas cores, e os meses anteriores ficam com 40% de opacidade: a leitura do mês continua igual, só a atenção muda.
96. A visão geral segue a disposição do Wise, pedido do usuário: 6 cartões grandes, cada um com uma ideia, em vez de muitos blocos pequenos. As listas de próximos lançamentos e de contas saem dela, porque já estão na agenda e em Contas.
97. O destaque usa uma cor própria (amarelo-limão `#e3f264`, com texto escuro), e não o verde da marca: o verde continua nos botões e links, e o limão marca o cartão de destaque e as escolhas dentro dos cartões (a pílula marcada, o balão do mês, o "Pagar" da fatura e o avatar).
98. No desktop, o nome do usuário e o "Sair" vão para o menu lateral, como no Wise; a barra do topo sai.
99. Com a disposição do Wise, saem da visão geral as ações rápidas em ícones e as "Últimas movimentações" que o plano anterior previa: ficam um botão "Nova movimentação" no topo (no celular, o "+" do menu) e os 6 cartões. As movimentações recentes continuam a um toque, em Movimentações.
100. O "Saldo nas contas" vem primeiro (também no celular), e o cartão de destaque em limão é o segundo: o saldo é o número que a pessoa procura ao abrir o app.
101. A importação fica dentro de Movimentações (botão "Importar extrato" e rotas `/movimentacoes/importar…`), sem item novo no menu: o menu inferior do celular já tem quatro destinos.
102. As linhas lidas ficam `PENDING` até o mapeamento (situação nova em `import_rows`), e o mapeamento pode ser refeito enquanto o lote está em revisão: errar a coluna não obriga a enviar o arquivo de novo.
103. A possível duplicata entra ignorada (RN-55: "a sugestão padrão é ignorá-las"). A coluna `possible_duplicate` guarda o aviso mesmo depois que o usuário reativa a linha.
104. A quitação só é sugerida quando há um único lançamento candidato. Com dois ou mais, a linha fica como receita ou despesa e o usuário escolhe, para não quitar o lançamento errado sem perceber.
105. A categoria sugerida vem do histórico (mesma descrição normalizada) e, sem histórico, de "Outras despesas" ou "Outras receitas": a revisão de um extrato de 200 linhas não pode exigir 200 escolhas.
106. O XLSX é lido com o fastexcel-reader 0.19.0, que é leve e só de leitura, em vez do Apache POI. Só a primeira aba é lida.
107. Transferência para cartão não entra na importação: pagar a fatura é quitar o lançamento da fatura (RN-96), que já aparece entre as sugestões.
108. Codificação do CSV: UTF-8 (com ou sem BOM) e, se o arquivo não for UTF-8 válido, ISO-8859-1. O separador é o que mais aparece na primeira linha entre `;`, `,` e tabulação.

Decisões da fase 8 (2026-12-09). A 109 é do usuário; as outras foram propostas pelo implementador com aprovação delegada; revisar no PR:

109. **Do usuário:** sem backup por enquanto; o banco fica só no volume da VPS. Se a VPS ou o volume se perderem, os dados se perdem. O README da prévia traz o comando para uma cópia manual.
110. "Instalar app" fica no "Mais" e no rodapé do menu lateral, ao lado do tema, e só aparece quando dá para instalar. No iPhone, que não tem o pedido de instalação, o botão mostra o passo a passo.
111. Versão nova pede um toque em "Atualizar" em vez de recarregar sozinha: um formulário pela metade não se perde. Quem já tinha o app aberto na versão anterior recebe a nova quando fechar e abrir o app.
112. A cor da barra do sistema passa do verde da marca para o fundo da tela (claro ou escuro, conforme o tema), como no Wise: a barra some na tela em vez de virar uma faixa verde.
113. A `latest` só anda depois do teste de fumaça: uma imagem que não sobe nunca chega à VPS. Cada imagem também fica marcada com o commit, para voltar versão sem compilar.
114. O CSP não permite script de fora nem inline (o `tema.js` já é um arquivo). Estilos inline são permitidos, porque os gráficos e as barras usam `style`.

Decisões da paleta do Wise (2026-12-09; o pedido é do usuário, os detalhes são do implementador; revisar no PR):

115. O texto apagado do escuro é `#a3a2aa`, e não o `#807f87` da imagem: o da imagem tem contraste 3:1 sobre o cartão, abaixo do mínimo de 4,5:1 para texto pequeno.
116. Receitas em lilás (a cor do balão de dica do Wise) e despesas em coral. As duas passam no validador de daltonismo nos dois temas. O Wise só tem barras cinza e uma amarela, o que não separa receita de despesa.
117. Verde e vermelho continuam só como cor de valor positivo e negativo, sempre com sinal ou seta: o Wise não tem cor de situação, e o app precisa dela.
118. O foco do teclado usa a tinta de destaque (amarelo no escuro e carvão no claro) no lugar do azul.
119. O cartão de destaque e o acento passam a ser o mesmo amarelo: o limão da decisão 97 vira o amarelo do Wise.

Decisões da fase 9 (2026-12-10; o pedido é do usuário, o escopo e os detalhes são do implementador; revisar no PR):

120. O estorno é um tipo novo de movimentação (`REFUND`), e não uma receita: receita inflaria o "entrou no mês", e o estorno precisa descontar o gasto da categoria da compra.
121. O estorno cai na fatura pela data, como uma compra, e a fatura pode ficar com crédito (total negativo), como nos bancos. Levar o crédito sozinho para a fatura seguinte entraria em cadeia sem fim quando não há compras futuras; quem leva é o usuário, pelo mesmo botão do rotativo.
122. O rotativo é pedido pelo usuário ("Levar o saldo…"), e não automático no vencimento: o app não sabe se a pessoa pagou fora dele, e mover dívida sem pedir confundiria a agenda.
123. Juros e IOF do rotativo são informados pelo usuário (o valor vem na fatura do banco), e não calculados: cada banco calcula de um jeito.
124. O par de itens "Saldo da fatura de março" (−X e +X) mantém a soma dos itens igual ao total em todas as faturas, sem movimentação nova: a dívida já está no saldo do cartão.

Decisões da fase 10 (2026-12-10; propostas pelo implementador, aprovação delegada; revisar no PR):

125. Empréstimo não é conta: o saldo devedor sai do cronograma (RN-104), e as parcelas são despesa quando pagas (regime de caixa), como o usuário já vê o parcelamento. Uma conta de passivo separaria juros de amortização no gasto do mês, mas obrigaria cada quitação a virar duas movimentações.
126. O recebimento é um tipo próprio de movimentação (`LOAN_DISBURSEMENT`), e não receita nem transferência: receita inflaria o "entrou no mês", e transferência pediria uma conta de origem que não existe.
127. A taxa é mensal, como os bancos mostram no contrato ("1,49% a.m."); a taxa anual fica para depois.
128. A prévia do cronograma vem do servidor (`/loans/preview`), para a tela e o contrato gravado usarem exatamente a mesma conta.

Decisões da fase 11 (2026-12-10; propostas pelo implementador, aprovação delegada; revisar no PR):

129. Convite por e-mail com link, e não código: o mesmo caminho da senha esquecida, e o link já leva ao login ou ao cadastro.
130. Só aceita quem está logado com o mesmo e-mail do convite: um link encaminhado não dá acesso a outra pessoa.
131. Todo membro vê e lança tudo do espaço; não há permissão por conta ou categoria, porque o espaço é a unidade de isolamento (§1). Administrador e dono, além disso, gerenciam as pessoas.
132. "Compartilhar" fica no menu lateral (desktop) e no "Mais" (celular), junto de Categorias.
133. Compartilhar será do plano Pro na fase 13; até lá, fica liberado para todos.

Decisões da fase 12 (2026-12-10; propostas pelo implementador, aprovação delegada; revisar no PR):

134. Avisos dentro do app e num e-mail diário de resumo, e não um e-mail por aviso: o SMTP da Hostinger aceita 100 envios por dia. O push do PWA fica para depois (pede chaves VAPID e a inscrição de cada aparelho).
135. Um job diário às 08:00 gera todos os avisos, inclusive o de limite: o alerta de gasto chega na manhã seguinte, não na hora da compra. Custo: até um dia de atraso no alerta.
136. "A cada X dias" conta a partir de uma data fixa (dias desde 01/01/2000 múltiplos de X), sem guardar estado. Mudar X muda a próxima data.
137. Os limites de gasto são do espaço (valem para todos); as preferências são de cada pessoa.
138. Todo membro ativo recebe avisos com as próprias preferências. Padrão: tudo ligado no app; e-mail desligado.

Decisões da fase 13 (2026-12-10; propostas pelo implementador, aprovação delegada; revisar no PR):

139. Os espaços que já existiam viram Pro como cortesia, sem fim: nada para de funcionar para quem já usa (inclusive a conta de demonstração).
140. Espaço novo tem 14 dias de Pro em teste, contados da criação, sem pedir cartão.
141. No Grátis, o recurso Pro bloqueia só o que é novo (importar, estornar, lançar encargo, levar saldo, novo empréstimo, convidar, novo limite e os avisos do job). Nada some: o que já existe continua visível e pode ser editado ou cancelado.
142. A assinatura é do espaço e quem paga é o dono. Num espaço compartilhado, o Pro vale para todos os membros.
143. Cobrança recorrente pelo Mercado Pago (assinatura sem plano associado, com o valor da configuração). O app não guarda dados de cartão; a situação vem sempre da consulta à API do Mercado Pago.

Decisões do acabamento visual (§10.17, 2026-12-10; propostas pelo implementador; revisar no PR):

144. Todos os botões viram pílula, como o "Nova movimentação" da visão geral já era. Antes, cada tela tinha um raio.
145. A fonte continua a do sistema (Segoe UI no Windows, SF no Apple), sem fonte baixada. O ganho vem do espaçamento das letras e dos algarismos de largura fixa.
146. As animações soltam a camada ao terminar (`animation-fill-mode: backwards`). Se a camada ficasse presa, o Windows perderia o ClearType e o texto ficaria mais fino.
147. O desfoque do topo no celular fica num fundo à parte (`::before`). No próprio topo, ele prenderia o menu inferior (fixo) dentro do topo.

Decisões da troca de tela e do "+" (§10.18, 2026-12-10; propostas pelo implementador; revisar no PR):

148. O degradê da troca de tela é uma máscara animada, e não uma camada por cima. A camada teria de ter a cor do fundo e taparia as sombras e o menu. A máscara só existe durante a animação, pela mesma razão da decisão 146.
149. A decolagem vale para o lançamento novo (movimentação, quitação e saldo inicial), não para a edição: é o "lançar" que o "+" representa.
150. No desktop, a bolinha sai do botão Salvar, porque o "+" só existe no menu do celular.

Decisões da barra de status do iPhone (§10.19, 2026-12-10; propostas pelo implementador; revisar no PR):

151. A barra de status do iPhone fica `black-translucent` no tema escuro e `default` no claro, escolhida ao abrir o app. Translúcida no claro, ela deixaria o relógio branco sobre o fundo claro. O `black` daria uma faixa preta, que não é a cor do tema.
152. A cor do topo do celular fica no próprio elemento, com 86% de opacidade (acima dos 75% de que o Safari precisa para usar a cor). No `::before`, o Safari leria a cor uma vez só e não acompanharia a troca de tema.

Decisão do período em "A pagar e receber" (§10.20, 2026-12-10; aprovada pelo usuário):

153. O padrão é 30 dias, e não 7: com 7, uma conta mensal que vence daqui a 10 dias sumiria da lista. O período só limita o futuro, para nenhuma conta vencida sumir da vista.

Decisões do Resumo (§10.21, 2026-12-10; 154 é do usuário, as outras são propostas pelo implementador; revisar no PR):

154. O Resumo fica no menu (lateral no computador, "Mais" no celular), e os cartões de gráfico da visão geral levam a ele pela setinha do canto. Não há botão "Ver resumo".
155. A variação compara com o período anterior inteiro, como na visão geral (decisão 93). Assim, o mesmo mês mostra o mesmo selo nas duas telas.
156. A semana vai de segunda a domingo.
157. O Resumo tem uma consulta própria no servidor (`/summary`). Somar por dia e por categoria no navegador exigiria baixar todas as movimentações do período.
158. O Dia reaproveita a lista de Movimentações para mostrar o que foi gasto, sem consulta nova.

Decisões dos cartões lado a lado (§10.22, 2026-12-10; disposição aprovada pelo usuário, os detalhes são do implementador):

159. A visão geral tem três faixas: o saldo, os quatro números em par e os gráficos. Receitas fica ao lado de Despesas, e não Faturas ao lado de Despesas, como o usuário sugeriu primeiro. Entrou contra saiu é a leitura natural do mês; Faturas faz par com A pagar, porque os dois são o que vem pela frente.
160. As colunas das listas e da visão geral seguem a largura da área de conteúdo (container query), não a da janela. Com o menu lateral, a mesma janela tem áreas de larguras diferentes.
161. Em Movimentações, os filtros ficam recolhidos no celular atrás de um botão com o número dos ativos. Em A pagar e receber, a situação e o período já são compactos e continuam à vista.

Decisões de nada fora da margem (§10.23, 2026-12-10; propostas pelo implementador; revisar no PR):

162. Os campos de data perdem a aparência nativa do iPhone e ficam com a cara dos outros campos. É o contorno conhecido do erro do iOS 26 (WebKit bug 301648, ainda aberto no iOS 26.5), e o seletor de data do sistema continua abrindo.
163. As partes de A pagar e receber quebram em linhas no lugar de rolar para o lado. Rolando, a aba da ponta ficava cortada ou fora da tela, e no celular não se via que havia mais partes.
164. Na importação, a coluna única com sinal pode vir como extrato da conta (gasto negativo) ou como fatura de cartão (gasto positivo; estorno e pagamento negativos). O servidor sugere a convenção pelo arquivo (descrições de dinheiro que entra e, sem elas, a maioria dos sinais), e a pessoa confirma no passo 2 vendo na prévia como cada linha vai entrar. O padrão continua sendo o extrato da conta. A importação segue indo para contas que não são cartão (decisão 27): o arquivo da fatura entra na conta escolhida.
