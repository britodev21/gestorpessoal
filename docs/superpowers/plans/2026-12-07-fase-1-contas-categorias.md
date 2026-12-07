# Fase 1 — Contas e categorias: Plano de Implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** CRUD, arquivamento e exclusão de contas financeiras e categorias, com saldo atual, auditoria e telas no frontend, conforme o alinhamento aprovado em 2026-12-07.

**Architecture:** Novo módulo `account` no backend (tabela `financial_accounts` com RLS) e ampliação do módulo `category`. Regras de exclusão vêm das FKs do banco (violação → 409); auditoria por um componente em `shared/audit`. No frontend, páginas em `src/modules/accounts` e `src/modules/categories`, sobre o `ApiClient` existente.

**Tech Stack:** Java 21, Spring Boot 4.2 (Hibernate 7.4, Jackson 3.1, Flyway 12.11, JUnit 6.1), PostgreSQL 18.4, React 19 + Vite 8 + TypeScript 7, Vitest 5, `lucide-react` (novo).

**Spec:** `docs/architecture.md` §10.2 (telas, fluxos e endpoints da fase 1), §7, §8 e §12 itens 28–32; `docs/database.md` §1, §3.3 `financial_accounts`, §4 e §5; `docs/business-rules.md` RN-01, RN-02, RN-03, RN-62, RN-70, RN-80, RN-81.

## Global Constraints

- Branch `fase-1-contas-categorias` (worktree `.claude/worktrees/fase-1-contas-categorias`), base `fase-0-fundacao`. **Commit e push a cada passo de commit.** Nada vai para o `main`; ao final abre-se um PR com base `fase-0-fundacao`.
- Os servidores de desenvolvimento do usuário rodam na pasta principal (`fase-0-fundacao`). Não pará-los nem mexer em arquivos fora do worktree.
- Tudo o que vale para a fase 0 continua valendo (módulos só se usam por `application/`, `gestor_app` sem `BYPASSRLS`, RLS forçado em toda tabela com `tenant_id`, Problem Details em pt-BR, testes contra PostgreSQL real).
- Dinheiro: `NUMERIC(15,2)` no banco, `BigDecimal` escala 2 no Java (`HALF_UP`), **string decimal** no JSON (`"2000.50"`, `"-150.00"`). Entrada validada com `@Digits(integer = 13, fraction = 2)`.
- "Hoje" é sempre no fuso do tenant (`tenants.timezone`, padrão `America/Sao_Paulo`), a partir do `Clock` da aplicação.
- Tipos de conta nesta fase: `BANK`, `WALLET`, `CASH` (rótulos: "Conta bancária", "Carteira digital", "Dinheiro"). `CREDIT_CARD` só na fase 5.
- Id inexistente ou de outro tenant → **404**, nunca 403 (RN-62).
- Auditoria (RN-70) na mesma transação: `DELETE`, `ARCHIVE`, `REACTIVATE` de contas e categorias, e `UPDATE_INITIAL_BALANCE` de contas. `entity_type`: `FINANCIAL_ACCOUNT` ou `CATEGORY`. `changes` = `{"before": ..., "after": ...}`.
- Frontend: CSS Modules + tokens, sem biblioteca de componentes; ícones só de `lucide-react`; moeda com `Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })`; sem conexão, botões que alteram dados ficam desabilitados.
- Nenhuma regra nova sem estar em `docs/`: se um passo decidir algo novo, o mesmo commit atualiza a documentação.

## Review Focus

1. **Valor digitado no formato brasileiro** ("1.234,56", "-50", "R$ 10", "1.234", "10,5"): o usuário espera o valor certo gravado; lixo ("1,2,3", "abc", 14 dígitos inteiros) vira erro no campo, sem requisição. Teste na Task 5 (`parseMoneyInput`) e na Task 6 (formulário).
2. **Nome repetido com outra caixa** ("Nubank" e " nubank "): 409 com erro no campo `name`; o mesmo nome em outro tenant, ou categoria de outro tipo, é aceito. Testes nas Tasks 3 e 4.
3. **Id de conta ou categoria de outro tenant** em GET, PUT, DELETE, archive e reactivate: 404, sem alterar nada. Testes nas Tasks 3 e 4.
4. **Arquivar conta com saldo negativo ou de centavos** ("-0.01", "10.00"): 409; com "0.00", arquiva. Teste na Task 3.
5. **Troca de espaço entre um 401 e a nova tentativa**: a gravação repetida vai para o tenant original, não para o novo. Teste na Task 5.

---

### Task 1: Tabela `financial_accounts`

**Files:**
- Create: `backend/src/main/resources/db/migration/V5__contas.sql`
- Test: `backend/src/test/java/tech/brunobrito/gestorpessoal/account/FinancialAccountsTableTest.java`

**Interfaces:**
- Produces: tabela `financial_accounts` exatamente como em `database.md` §3.3 (CHECK de tipo só com `BANK`, `WALLET`, `CASH`; constraint `financial_accounts_tenant_id_key UNIQUE (tenant_id, id)`; índice único `financial_accounts_tenant_name_key ON (tenant_id, lower(name))`; RLS `ENABLE` + `FORCE` + política `tenant_isolation`; `GRANT DELETE` ao `${app_role}`).

- [ ] **Step 1: Write the failing test** — `FinancialAccountsTableTest extends IntegrationTest`, inserindo via `jdbc` dentro de `TenantContextHolder.runInTenant(tenant, () -> tx.executeWithoutResult(...))`:
  - `defaultsApply`: inserir só `tenant_id, name, account_type` → `initial_balance = 0.00`, `currency = 'BRL'`, `is_active = true`, `initial_balance_date = current_date`.
  - `creditCardTypeIsRejectedForNow`: `account_type = 'CREDIT_CARD'` → `assertSqlState("23514", ...)`.
  - `otherCurrencyIsRejected`: `currency = 'USD'` → `23514`.
  - `nameIsUniquePerTenantIgnoringCase`: "Nubank" e depois "nubank" no mesmo tenant → `23505`; "Nubank" em outro tenant → aceito.
  - `tenantSeesOnlyItsOwnAccounts`: conta em A e em B; `select count(*)` no contexto de A = 1.
  - `insertingIntoAnotherTenantIsRejected`: no contexto de A, inserir com `tenant_id` de B → `42501`.

- [ ] **Step 2: Run test to verify it fails**
Run: `cd backend && ./mvnw -q test -Dtest=FinancialAccountsTableTest`
Expected: FAIL — `relation "financial_accounts" does not exist`.

- [ ] **Step 3: Write `V5__contas.sql`** seguindo o padrão de `V3__categorias.sql` (comentário de cabeçalho citando `database.md` §3.3; `initial_balance_date date NOT NULL DEFAULT current_date`; `currency char(3) NOT NULL DEFAULT 'BRL'`).

- [ ] **Step 4: Run test to verify it passes**
Run: `cd backend && ./mvnw -q test -Dtest='FinancialAccountsTableTest,RlsCoverageTest,SchemaTest'`
Expected: PASS (o `RlsCoverageTest` já cobre a nova tabela pelo catálogo).

- [ ] **Step 5: Commit** — `feat(db): tabela financial_accounts com RLS`.

### Task 2: Peças compartilhadas — auditoria, "hoje" do tenant e erros com campo

**Files:**
- Create: `backend/src/main/java/tech/brunobrito/gestorpessoal/shared/audit/AuditLog.java`
- Modify: `backend/src/main/java/tech/brunobrito/gestorpessoal/shared/tenant/TenantContextHolder.java` (novo `require()`)
- Modify: `backend/src/main/java/tech/brunobrito/gestorpessoal/shared/web/ApiException.java`, `ApiExceptionHandler.java` (erros de campo)
- Modify: `backend/src/main/java/tech/brunobrito/gestorpessoal/tenant/application/TenantService.java` (novo `today`)
- Modify: `backend/src/test/java/tech/brunobrito/gestorpessoal/support/MutableClock.java` (novo `set(Instant)`)
- Test: `backend/src/test/java/tech/brunobrito/gestorpessoal/shared/audit/AuditLogTest.java`, `backend/src/test/java/tech/brunobrito/gestorpessoal/tenant/TenantTodayTest.java`

**Interfaces:**
- Produces:
  - `AuditLog` (`@Component`): `void record(String entityType, UUID entityId, String action, Object before, Object after)`. `@Transactional(propagation = MANDATORY)`. `tenant_id` = `TenantContextHolder.require()`; `user_id` = `sub` do `JwtAuthenticationToken` no `SecurityContextHolder`, ou `null` sem autenticação; `changes` = JSON `{"before": before, "after": after}` (serializado com o `JsonMapper` do Spring, gravado com `?::jsonb`).
  - `TenantContextHolder.require(): UUID` — lança `IllegalStateException("Nenhum tenant no contexto")` se vazio.
  - `ApiException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors)` (construtor protegido novo; o antigo passa `Map.of()`) e `Map<String, String> fieldErrors()`. O handler põe `errors` no Problem Details quando o mapa não está vazio.
  - `TenantService.today(UUID tenantId): LocalDate` — `LocalDate.now(clock.withZone(ZoneId.of(tenant.getTimezone())))`.
  - `MutableClock.set(Instant instant)`.

- [ ] **Step 1: Write the failing tests**
  - `AuditLogTest.recordsChangesWithUserInsideTenantTransaction`: com um `JwtAuthenticationToken` de `sub = userId` no `SecurityContextHolder` (limpar no `@AfterEach`), dentro de `runInTenant` + `tx`, `record("CATEGORY", id, "ARCHIVE", Map.of("active", true), Map.of("active", false))` → linha em `audit_logs` com `user_id = userId`, `action = 'ARCHIVE'`, `entity_type = 'CATEGORY'`, `changes->'before'->>'active' = 'true'` e `changes->'after'->>'active' = 'false'`.
  - `AuditLogTest.recordsNullUserWithoutAuthentication`: sem autenticação → `user_id is null`.
  - `AuditLogTest.requiresTransaction`: chamar fora de transação → `IllegalTransactionStateException`.
  - `TenantTodayTest.todayUsesTenantTimezone`: `clock.set(Instant.parse("2026-12-07T02:30:00Z"))`, tenant novo (fuso padrão) → `tenantService.today(id)` = `2026-12-06`; `clock.set(Instant.parse("2026-12-07T03:30:00Z"))` → `2026-12-07`.

- [ ] **Step 2: Run tests to verify they fail**
Run: `cd backend && ./mvnw -q test -Dtest='AuditLogTest,TenantTodayTest'`
Expected: FAIL de compilação (`AuditLog`, `today`, `set` não existem).

- [ ] **Step 3: Implement** as interfaces acima.

- [ ] **Step 4: Run tests to verify they pass**
Run: `cd backend && ./mvnw -q test -Dtest='AuditLogTest,TenantTodayTest,ModuleBoundariesTest'`
Expected: PASS.

- [ ] **Step 5: Commit** — `feat(shared): auditoria, data de hoje no fuso do tenant e erros de campo`.

### Task 3: Módulo `account` — API de contas

**Files:**
- Create em `backend/src/main/java/tech/brunobrito/gestorpessoal/account/`:
  - `domain/AccountType.java`, `domain/FinancialAccount.java`
  - `infrastructure/FinancialAccountRepository.java`
  - `application/AccountService.java`, `application/AccountCommand.java`, `application/AccountResponse.java`, `application/AccountException.java`
  - `api/AccountController.java`, `api/AccountRequest.java`
- Create: `backend/src/test/java/tech/brunobrito/gestorpessoal/support/ReferencingTable.java`
- Modify: `backend/src/test/java/tech/brunobrito/gestorpessoal/support/IntegrationTest.java` (helpers de requisição autenticada com tenant e de leitura de auditoria)
- Modify: `backend/src/test/java/tech/brunobrito/gestorpessoal/ModuleBoundariesTest.java` (módulos descobertos pelos pacotes)
- Test: `backend/src/test/java/tech/brunobrito/gestorpessoal/account/AccountApiTest.java`

**Interfaces:**
- Consumes: `AuditLog.record`, `TenantContextHolder.require`, `TenantService.today`, `ApiException` com `fieldErrors` (Task 2).
- Produces:
  - `AccountService`: `List<AccountResponse> listAccounts()`, `AccountResponse getAccount(UUID id)`, `AccountResponse createAccount(AccountCommand c)`, `AccountResponse updateAccount(UUID id, AccountCommand c)`, `AccountResponse archiveAccount(UUID id)`, `AccountResponse reactivateAccount(UUID id)`, `void deleteAccount(UUID id)`.
  - `AccountCommand(String name, AccountType type, BigDecimal initialBalance, LocalDate initialBalanceDate)` (`initialBalanceDate` pode ser `null` = hoje).
  - `AccountResponse(UUID id, String name, AccountType type, String initialBalance, LocalDate initialBalanceDate, String balance, boolean active)` — valores com `setScale(2).toPlainString()`. Nesta fase, `balance` = saldo inicial (RN-03 sem movimentações), calculado num único método `currentBalance(FinancialAccount)` que a fase 2 amplia.
  - Rotas de §10.2 em `/api/v1/accounts`; `POST` responde 201 com `Location: /api/v1/accounts/{id}`.
  - Teste: `ReferencingTable.create(Environment env, String referencedTable)` cria, como `gestor_owner` (`DB_URL`, `DB_OWNER_USER`, `DB_OWNER_PASSWORD`), a tabela `test_refs_<tabela>(tenant_id uuid, ref_id uuid, FOREIGN KEY (tenant_id, ref_id) REFERENCES <tabela>(tenant_id, id))`; `insert(UUID tenantId, UUID refId)`; `close()` apaga a tabela (`AutoCloseable`).
  - Teste: em `IntegrationTest`, `String tenantOf(RegisteredUser)`, `MvcTestResult call(HttpMethod method, String uri, RegisteredUser user, String tenantId, Object bodyOrNull)` e `List<String> auditActions(UUID tenantId, UUID entityId)` (ações em ordem de criação).

Textos fixos (Problem Details):

| Situação | Status | `title` | `detail` / erro de campo |
|---|---|---|---|
| Não encontrada | 404 | Conta não encontrada | A conta não existe ou foi excluída. |
| Nome repetido | 409 | Nome já usado | `errors.name` = "Já existe uma conta com esse nome." |
| Arquivar com saldo | 409 | Saldo diferente de zero | Só é possível arquivar uma conta com saldo zero. |
| Editar arquivada | 409 | Conta arquivada | Reative a conta para editá-la. |
| Excluir em uso | 409 | Conta em uso | Esta conta já tem lançamentos. Arquive-a em vez de excluir. |
| Data futura | 400 | Dados inválidos | `errors.initialBalanceDate` = "A data do saldo não pode estar no futuro." |

Mensagens de validação de `AccountRequest`: `name` "Informe o nome." / "Use no máximo 100 caracteres."; `type` "Escolha o tipo da conta."; `initialBalance` "Informe o saldo inicial." / "Use até 13 dígitos e 2 casas decimais.". O construtor compacto faz `trim()` do nome.

- [ ] **Step 1: Write the failing test** — `AccountApiTest extends IntegrationTest` (usuários via `registerUser`, "hoje" = `LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo")))`):
  - `createsAccountWithTodayAsDefaultDate`: POST `{name:"Nubank", type:"BANK", initialBalance:"2000.50"}` → 201, `Location` termina com o id, `initialBalance = "2000.50"`, `balance = "2000.50"`, `initialBalanceDate = hoje`, `active = true`.
  - `listsAccountsByNameIgnoringCase`: "banco", "Alfa", "Caixa" → GET devolve `["Alfa", "banco", "Caixa"]`.
  - `acceptsNegativeInitialBalance`: `"-150.00"` → `balance = "-150.00"`.
  - `rejectsInvalidInput` (`@ParameterizedTest`): nome em branco → `errors.name`; nome com 101 caracteres → `errors.name`; sem `type` → `errors.type`; `"10.555"` e `"10000000000000.00"` → `errors.initialBalance`. Todos 400 e nenhuma conta criada.
  - `rejectsFutureInitialBalanceDate`: `initialBalanceDate = hoje + 1` → 400 com a mensagem da tabela.
  - `rejectsDuplicateNameIgnoringCase`: "Nubank" e depois `" nubank "` → 409 com `errors.name`; "Nubank" em outro usuário → 201; renomear outra conta para "NUBANK" via PUT → 409.
  - `updateAuditsOnlyInitialBalanceChanges`: PUT trocando só o nome → 200 e `auditActions` vazio; PUT trocando `initialBalance` para `"10.00"` → 200 e `auditActions = ["UPDATE_INITIAL_BALANCE"]`, com `changes->'before'->>'initialBalance' = '2000.50'`.
  - `otherTenantsAccountIsNotFound`: com o id de uma conta de B, as cinco operações de A (GET, PUT, archive, reactivate, DELETE) → 404 "Conta não encontrada"; a conta de B continua intacta. Um UUID aleatório também → 404.
  - `archiveRequiresZeroBalance`: saldos `"10.00"` e `"-0.01"` → 409 "Saldo diferente de zero"; `"0.00"` → 200 com `active = false`; arquivar de novo → 200 e `auditActions = ["ARCHIVE"]` (um só).
  - `archivedAccountMustBeReactivatedBeforeEditing`: PUT em arquivada → 409 "Conta arquivada"; reactivate → 200 com `active = true`; PUT → 200; `auditActions = ["ARCHIVE", "REACTIVATE"]`.
  - `deletesUnusedAccount`: DELETE → 204; GET → 404; `auditActions = ["DELETE"]`.
  - `referencedAccountCannotBeDeleted`: `try (ReferencingTable refs = ReferencingTable.create(env, "financial_accounts"))`, `refs.insert(tenant, accountId)` → DELETE → 409 "Conta em uso"; GET → 200.

- [ ] **Step 2: Run test to verify it fails**
Run: `cd backend && ./mvnw -q test -Dtest=AccountApiTest`
Expected: FAIL (404 nas rotas, ou falha de compilação dos helpers).

- [ ] **Step 3: Implement** o módulo. Decisões que o teste não fixa:
  - Nome repetido: consulta antes (`existsByNameIgnoreCase` / `existsByNameIgnoreCaseAndIdNot`) e, por segurança, `DataIntegrityViolationException` no `flush` também vira o 409 de nome.
  - Exclusão: `delete` + `flush` dentro de `try`; `DataIntegrityViolationException` vira 409 "Conta em uso" (a transação é desfeita).
  - Busca por id: `findById` com o RLS; ausente → 404.
  - `FinancialAccount` com `@CreationTimestamp`/`@UpdateTimestamp` como `Category`; `currency` mapeada com `@JdbcTypeCode(SqlTypes.CHAR)`.
  - `ModuleBoundariesTest`: trocar a lista fixa pelos pacotes de primeiro nível de `tech.brunobrito.gestorpessoal` (menos `shared`), lidos das `JavaClasses` importadas.

- [ ] **Step 4: Run tests to verify they pass**
Run: `cd backend && ./mvnw -q test -Dtest='AccountApiTest,ModuleBoundariesTest,RlsCoverageTest'`
Expected: PASS.

- [ ] **Step 5: Commit** — `feat(account): API de contas com arquivamento, exclusão e auditoria`.

### Task 4: Módulo `category` — CRUD, arquivamento e exclusão

**Files:**
- Modify em `backend/src/main/java/tech/brunobrito/gestorpessoal/category/`: `domain/Category.java` (fábrica `create` e métodos `update`, `archive`, `reactivate`), `infrastructure/CategoryRepository.java`, `application/CategoryService.java`, `api/CategoryController.java`
- Create: `application/CategoryCommand.java`, `application/CategoryException.java`, `api/CategoryRequest.java`
- Modify: `docs/architecture.md` §10.2 (nota sobre RN-02 na fase 1)
- Test: `backend/src/test/java/tech/brunobrito/gestorpessoal/category/CategoryApiTest.java`

**Interfaces:**
- Consumes: os mesmos da Task 3, mais `ReferencingTable` e os helpers de `IntegrationTest`.
- Produces:
  - `CategoryService`: `listCategories()` (já existe; continua por tipo e nome), `CategoryResponse getCategory(UUID id)`, `createCategory(CategoryCommand c)`, `updateCategory(UUID id, CategoryCommand c)`, `archiveCategory(UUID id)`, `reactivateCategory(UUID id)`, `void deleteCategory(UUID id)`.
  - `CategoryCommand(String name, CategoryType type, String color, String icon)`.
  - Rotas de §10.2 em `/api/v1/categories`.

Textos fixos: 404 "Categoria não encontrada" / "A categoria não existe ou foi excluída."; 409 "Nome já usado" com `errors.name` = "Já existe uma categoria de despesa com esse nome." (ou "de receita"); 409 "Categoria arquivada" / "Reative a categoria para editá-la."; 409 "Categoria em uso" / "Esta categoria já está em uso. Arquive-a em vez de excluir.". Validação de `CategoryRequest`: `name` "Informe o nome." / "Use no máximo 60 caracteres."; `type` "Escolha o tipo da categoria."; `color` (`^#[0-9A-Fa-f]{6}$`) "Escolha uma cor válida."; `icon` (`^[a-z0-9-]{1,50}$`) "Escolha um ícone válido.".

**RN-02 nesta fase:** nada referencia categorias ainda, então a troca de tipo é sempre permitida. A checagem "tipo não muda se a categoria estiver em uso" entra na fase 2, junto com a primeira tabela que referencia categorias. Registrar essa nota em §10.2 no mesmo commit.

- [ ] **Step 1: Write the failing test** — `CategoryApiTest extends IntegrationTest`:
  - `createsCategory`: POST `{name:"Pets", type:"EXPENSE", color:"#C2416B", icon:"dog"}` → 201 com `Location`; GET lista 15 categorias.
  - `sameNameIsAllowedInTheOtherType`: "Freela" EXPENSE e "Freela" INCOME → 201 e 201; `" freela "` INCOME → 409 com `errors.name` = "Já existe uma categoria de receita com esse nome."; "moradia" EXPENSE (padrão) → 409 com "de despesa".
  - `rejectsInvalidInput` (`@ParameterizedTest`): nome em branco, nome com 61 caracteres, sem `type`, `color = "red"`, `icon = "Dog!"` → 400 com o erro no campo certo.
  - `updateCanChangeTypeWhileUnused`: PUT trocando nome, tipo, cor e ícone → 200 com os novos valores.
  - `otherTenantsCategoryIsNotFound`: as cinco operações com id de B → 404 "Categoria não encontrada".
  - `archiveAndReactivateAreIdempotentAndAudited`: archive, archive, PUT (→ 409 "Categoria arquivada"), reactivate, reactivate → `auditActions = ["ARCHIVE", "REACTIVATE"]`.
  - `deletesUnusedCategory`: DELETE → 204; GET → 404; `auditActions = ["DELETE"]`.
  - `referencedCategoryCannotBeDeleted`: com `ReferencingTable.create(env, "categories")` → DELETE → 409 "Categoria em uso".

- [ ] **Step 2: Run test to verify it fails**
Run: `cd backend && ./mvnw -q test -Dtest=CategoryApiTest`
Expected: FAIL (405/404 nas rotas novas).

- [ ] **Step 3: Implement** seguindo as decisões da Task 3 (consulta de nome por tipo: `existsByTypeAndNameIgnoreCase`; `tenant_id` da nova categoria via `TenantContextHolder.require()`).

- [ ] **Step 4: Run the whole backend suite**
Run: `cd backend && ./mvnw -q verify`
Expected: BUILD SUCCESS.

- [ ] **Step 5: Commit** — `feat(category): criar, editar, arquivar, reativar e excluir categorias`.

### Task 5: Frontend — base da fase (APIs, dinheiro, ícones, menu, tenant fixo no retry)

**Files:**
- Modify: `frontend/package.json` (`lucide-react`)
- Modify: `frontend/src/services/apiClient.ts`, `frontend/src/services/types.ts`, `frontend/src/services/categoryApi.ts`
- Create: `frontend/src/services/accountApi.ts`, `frontend/src/services/money.ts`, `frontend/src/hooks/useTenantData.ts`
- Create: `frontend/src/modules/categories/categoryIcons.tsx`, `frontend/src/modules/categories/categoryColors.ts`, `frontend/src/modules/accounts/accountTypes.ts`
- Modify: `frontend/src/layouts/AppLayout.tsx` (links "Contas" e "Categorias")
- Modify: `frontend/src/App.tsx` (exporta `AppRoutes`, sem `BrowserRouter`/`AuthProvider`, para os testes)
- Create: `frontend/src/test/renderApp.tsx`
- Test: `frontend/src/services/money.test.ts`, `frontend/src/services/apiClient.test.ts` (novo caso), `frontend/src/modules/categories/categoryIcons.test.tsx`, `frontend/src/layouts/AppLayout.test.tsx` (novo caso)

**Interfaces:**
- Produces:
  - `types.ts`: `AccountType = 'BANK' | 'WALLET' | 'CASH'`; `Account { id; name; type: AccountType; initialBalance: string; initialBalanceDate: string; balance: string; active: boolean }`; `AccountInput { name; type: AccountType; initialBalance: string; initialBalanceDate?: string }`; `CategoryInput { name; type: CategoryType; color; icon }`.
  - `createAccountApi(client)`: `listAccounts()`, `getAccount(id)`, `createAccount(input)`, `updateAccount(id, input)`, `archiveAccount(id)`, `reactivateAccount(id)`, `deleteAccount(id)`. `createCategoryApi(client)`: as mesmas sete, com `Category`/`CategoryInput`.
  - `money.ts`: `formatMoney(value: string): string` (BRL pt-BR); `formatMoneyInput(value: string): string` ("1234.5" → "1.234,50", sem "R$"); `parseMoneyInput(text: string): string | null` (canônico `"-1234.56"` ou `null`); `sumMoney(values: string[]): string` (soma em centavos inteiros, nunca `float`).
  - `useTenantData<T>(load: () => Promise<T>): { state: { status: 'loading' } | { status: 'ready'; data: T } | { status: 'error'; error: FormError }; reload(): void }` — generaliza o padrão de `HomePage` (resultado atrelado ao tenant ativo; `load` estável via `useCallback` do chamador).
  - `CATEGORY_ICONS: readonly { name: string; label: string }[]` com 24 ícones: home "Casa", utensils "Alimentação", car "Carro", heart-pulse "Saúde", graduation-cap "Educação", party-popper "Festa", shopping-bag "Compras", receipt "Conta", landmark "Banco", circle-ellipsis "Outros", briefcase "Trabalho", sparkles "Extra", trending-up "Investimento", circle-plus "Mais", tag "Etiqueta", gift "Presente", plane "Viagem", dog "Pet", baby "Bebê", dumbbell "Academia", smartphone "Celular", fuel "Combustível", shirt "Roupas", coffee "Café". `CategoryIcon({ name, size? })` renderiza o ícone do Lucide ou `Tag` para nome desconhecido, com `data-icon` igual ao nome efetivo.
  - `CATEGORY_COLORS`: `#1F5F4A`, `#2E7D5B`, `#4AA37C`, `#2F8F9D`, `#3E7CB1`, `#6A5ACD`, `#8E6C8A`, `#C2416B`, `#D0644A`, `#E0A030`, `#7A6F5A`, `#8A9490`.
  - `ACCOUNT_TYPES: readonly { type: AccountType; label: string }[]` com os rótulos de Global Constraints, e `accountTypeLabel(type)`.
  - `renderApp(path: string, handler: Handler)`: sessão restaurada (refresh 200 + `/me/tenants` com `t1`) e `AppRoutes` dentro de `MemoryRouter` + `AuthProvider`.

- [ ] **Step 1: Write the failing tests**
  - `money.test.ts` → `parseMoneyInput`: "1.234,56" → "1234.56"; "1234,5" → "1234.50"; "-50" → "-50.00"; "R$ 10" → "10.00"; "1.234" → "1234.00"; "10.5" → "10.50"; "0" → "0.00"; "1,2,3", "abc", "", "12345678901234" → `null`. `formatMoney("-1234.5")` casa com `/^-R\$\s1\.234,50$/`. `sumMoney(["0.10", "0.20", "-1.00"])` → "-0.70".
  - `apiClient.test.ts` → `keeps the original tenant when retrying after 401`: `getTenantId` devolve `t1` e, depois de `refresh`, `t2`; as duas chamadas saem com `X-Tenant-Id: t1`.
  - `categoryIcons.test.tsx`: `CategoryIcon name="dog"` → `data-icon="dog"`; `name="nao-existe"` → `data-icon="tag"`.
  - `AppLayout.test.tsx` → `has links to accounts and categories`: links "Contas" (`/contas`) e "Categorias" (`/categorias`).

- [ ] **Step 2: Run tests to verify they fail**
Run: `cd frontend && npx vitest run src/services src/modules src/layouts`
Expected: FAIL (módulos inexistentes; o tenant do retry sai `t2`).

- [ ] **Step 3: Implement.** `npm install lucide-react`. No `apiClient`, ler `getTenantId()` uma vez por `request`, antes do primeiro envio, e reusar no retry. Rotas novas ainda não existem: os links apontam para páginas criadas nas Tasks 6 e 7.

- [ ] **Step 4: Run tests, lint and build**
Run: `cd frontend && npx vitest run && npx oxlint && npm run build`
Expected: todos os testes passam, oxlint sem avisos, build ok.

- [ ] **Step 5: Commit** — `feat(frontend): base da fase 1 (APIs, dinheiro, ícones e menu)`.

### Task 6: Frontend — páginas de contas e visão geral

**Files:**
- Create: `frontend/src/modules/accounts/AccountsPage.tsx`, `AccountFormPage.tsx`, `Accounts.module.css`
- Create: `frontend/src/components/ConfirmAction.tsx`, `ConfirmAction.module.css`
- Modify: `frontend/src/pages/HomePage.tsx`, `HomePage.module.css`; `frontend/src/App.tsx` (rotas `/contas`, `/contas/nova`, `/contas/:id`)
- Test: `frontend/src/modules/accounts/AccountsPage.test.tsx`, `AccountFormPage.test.tsx`, `frontend/src/pages/HomePage.test.tsx`

**Interfaces:**
- Consumes: tudo o que a Task 5 produz; `useOnlineStatus`; `FormField`, `FormAlert`, `toFormError`, `fieldErrorsOf`.
- Produces: `ConfirmAction({ label, confirmLabel, message, onConfirm: () => Promise<void>, disabled? })` — botão que, ao clicar, mostra a mensagem com "{confirmLabel}" e "Cancelar"; erros de `onConfirm` ficam com quem chama.

Comportamento (de §10.2): lista com "Saldo total" (`sumMoney` das ativas), contas ativas com nome, rótulo do tipo e saldo (negativo em `--color-negative`), seção `<details>` "Arquivadas (n)" com botão "Reativar", estado vazio "Você ainda não tem contas." com o link "Criar primeira conta". Formulário com "Nome", "Tipo", "Saldo inicial" (`inputMode="decimal"`), "Saldo em" (`type="date"`, padrão hoje no navegador) e "Salvar"; na edição, `ConfirmAction` "Arquivar" (mensagem "Arquivar a conta {nome}?") e "Excluir" (mensagem "Excluir a conta {nome}? Essa ação não pode ser desfeita."). Conta arquivada: aviso "Conta arquivada. Reative para editar.", campos desabilitados e botão "Reativar". Sem conexão: "Salvar", "Arquivar", "Excluir" e "Reativar" desabilitados. Visão geral: saudação atual + "Saldo total" + contas ativas (links para `/contas/:id`) ou o estado vazio com "Criar primeira conta".

- [ ] **Step 1: Write the failing tests** (com `renderApp`):
  - `AccountsPage`: `shows active accounts, total and archived section` (duas ativas "2000.00" e "-150.50" → "R$ 1.849,50" no total; uma arquivada sob "Arquivadas (1)"); `reactivates an archived account` (clicar "Reativar" → `POST /accounts/a3/reactivate` e a conta aparece entre as ativas); `shows empty state` (lista vazia → link "Criar primeira conta" para `/contas/nova`).
  - `AccountFormPage`: `creates an account from a Brazilian-formatted value` (digitar "Nubank", tipo "Conta bancária", "1.234,56" → corpo `{name:"Nubank", type:"BANK", initialBalance:"1234.56", initialBalanceDate:<hoje>}` e navegação para `/contas`); `shows a field error for an invalid value without calling the API` ("1,2,3" → "Valor inválido. Use o formato 1.234,56." e nenhum `POST`); `shows the server's name error under the field` (409 com `errors.name`); `archived account is read-only until reactivated`; `deletes after confirmation` (DELETE só depois de "Excluir definitivamente"; depois navega para `/contas`); `shows why archiving failed` (409 "Saldo diferente de zero" aparece no alerta).
  - `HomePage`: `shows total and active accounts`; `shows the first-account call to action when there are none`.

- [ ] **Step 2: Run tests to verify they fail**
Run: `cd frontend && npx vitest run src/modules/accounts src/pages/HomePage.test.tsx`
Expected: FAIL (páginas inexistentes).

- [ ] **Step 3: Implement** as páginas, o `ConfirmAction` e as rotas.

- [ ] **Step 4: Run tests, lint and build**
Run: `cd frontend && npx vitest run && npx oxlint && npm run build`
Expected: tudo verde.

- [ ] **Step 5: Commit** — `feat(frontend): telas de contas e saldo total na visão geral`.

### Task 7: Frontend — páginas de categorias

**Files:**
- Create: `frontend/src/modules/categories/CategoriesPage.tsx`, `CategoryFormPage.tsx`, `Categories.module.css`
- Modify: `frontend/src/App.tsx` (rotas `/categorias`, `/categorias/nova`, `/categorias/:id`)
- Test: `frontend/src/modules/categories/CategoriesPage.test.tsx`, `CategoryFormPage.test.tsx`

**Interfaces:**
- Consumes: Task 5 (`createCategoryApi`, `CategoryIcon`, `CATEGORY_ICONS`, `CATEGORY_COLORS`, `useTenantData`) e Task 6 (`ConfirmAction`).

Comportamento (de §10.2): abas "Despesas" e "Receitas" (`role="tablist"`, aba ativa com `aria-selected`); categorias com `CategoryIcon` num círculo da sua cor; link "Nova categoria" para `/categorias/nova?tipo=EXPENSE` ou `?tipo=INCOME`, conforme a aba; `<details>` "Arquivadas (n)" com "Reativar". Formulário com "Nome", "Tipo" (`Despesa`/`Receita`), grupo de rádios "Cor" (12 amostras, `aria-label` com o hex) e grupo de rádios "Ícone" (24, `aria-label` com o rótulo pt-BR); padrões: tipo da query (ou `EXPENSE`), primeira cor, ícone `tag`. Edição, arquivamento, exclusão e modo sem conexão iguais aos de contas ("Categoria arquivada. Reative para editar.").

- [ ] **Step 1: Write the failing tests**
  - `CategoriesPage`: `shows expenses first and switches to incomes`; `new-category link follows the active tab` (`?tipo=INCOME` na aba Receitas); `reactivates an archived category`; `renders unknown icons with the generic icon`.
  - `CategoryFormPage`: `creates a category with the chosen color and icon` (corpo `{name:"Pets", type:"EXPENSE", color:"#C2416B", icon:"dog"}`); `preselects the type from the query string`; `shows the server's name error under the field`; `deletes after confirmation`.

- [ ] **Step 2: Run tests to verify they fail**
Run: `cd frontend && npx vitest run src/modules/categories`
Expected: FAIL (páginas inexistentes).

- [ ] **Step 3: Implement** as páginas e as rotas.

- [ ] **Step 4: Run the whole frontend suite, lint and build**
Run: `cd frontend && npx vitest run && npx oxlint && npm run build`
Expected: tudo verde.

- [ ] **Step 5: Commit** — `feat(frontend): telas de categorias com cor e ícone`.

### Task 8: Verificação ponta a ponta e documentação de execução

**Files:**
- Modify: `README.md` (rotas novas na seção de como testar, se a seção listar rotas)

- [ ] **Step 1: Suites completas**
Run: `cd backend && ./mvnw -q verify` e `cd frontend && npx vitest run && npx oxlint && npm run build`
Expected: tudo verde.

- [ ] **Step 2: Fumaça HTTP** — subir o backend do worktree em outra porta (`--server.port=8081`, mesmo banco `gestorpessoal`) e, com `curl`: cadastro → `POST /accounts` → `GET /accounts` (saldo como string) → archive com saldo (409) → `PUT` saldo 0 → archive (200) → `DELETE` (204) → `POST /categories` → `DELETE /categories/{id}` (204) → `audit_logs` com as ações. Derrubar o backend da porta 8081 no fim.
Expected: todos os status como esperado.

- [ ] **Step 3: Commit** (se o README mudou) — `docs: como testar a fase 1`.
