# Fase 2 — Movimentações: Plano de Implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Receitas, despesas e transferências, com edição, cancelamento, saldo atual por conta (RN-03), auditoria e telas, conforme o alinhamento aprovado em 2026-12-07. Junto, o fuso padrão dos espaços passa para `America/Campo_Grande`.

**Architecture:** Novo módulo `transaction` no backend (tabela `transactions` com RLS). Os módulos `account` e `category` não dependem dele: declaram em `application/` as interfaces `AccountMovements` (efeito das movimentações no saldo) e `CategoryUsage` (categoria em uso), que o módulo `transaction` implementa. O módulo `transaction` usa `AccountService` e `CategoryService` para travar e validar contas e categorias. No frontend, páginas em `src/modules/transactions` sobre o `ApiClient` existente.

**Tech Stack:** Java 21, Spring Boot 4.2 (Hibernate 7.4, Spring Data JPA com `Specification`, Jackson 3, Flyway, JUnit 6), PostgreSQL 18.4, React 19 + Vite + TypeScript, Vitest 5, `lucide-react`.

**Spec:** `docs/architecture.md` §10.3 (telas, fluxos e endpoints da fase 2), §7, §8 e §12 itens 34–45; `docs/database.md` §3.4 `transactions`; `docs/business-rules.md` RN-01 a RN-09, RN-62, RN-70, RN-80, RN-81.

## Global Constraints

- Branch `fase-2-movimentacoes` (worktree `.claude/worktrees/fase-2-movimentacoes`), base `fase-1-contas-categorias`. **Commit e push a cada passo de commit.** Nada vai para o `main`; ao final abre-se um PR com base `fase-1-contas-categorias`.
- Os servidores de desenvolvimento estão parados (o usuário pediu, a máquina tem pouca memória). Não subi-los, salvo na fumaça final. Rodar uma suíte Maven por vez.
- Tudo o que vale para as fases 0 e 1 continua valendo:
  - módulos só se usam por `application/`;
  - `gestor_app` sem `BYPASSRLS`, e RLS forçado em toda tabela com `tenant_id`;
  - Problem Details em pt-BR;
  - testes contra PostgreSQL real;
  - alterações travam a linha.
- Dinheiro: `NUMERIC(15,2)` no banco, `BigDecimal` escala 2 `HALF_UP` no Java, **string decimal** no JSON. Valor de movimentação sempre maior que zero (RN-04), entrada com `@Digits(integer = 13, fraction = 2)`.
- "Hoje" é sempre no fuso do tenant (`TenantService.today`), cujo padrão passa a ser `America/Campo_Grande` (UTC-4) na Task 1.
- Id inexistente ou de outro tenant no caminho → **404** (RN-62). Conta ou categoria inválida **no corpo** → **400** com erro no campo.
- Auditoria (RN-70) na mesma transação: `CREATE`, `UPDATE` e `CANCEL`, com `entity_type` `TRANSACTION`. `changes` = `{"before": ..., "after": ...}`.
- Movimentações nunca são apagadas: o `gestor_app` não recebe `DELETE` em `transactions`.
- Frontend:
  - CSS Modules e tokens, sem biblioteca de componentes, ícones do `lucide-react`;
  - moeda com `formatMoney`, datas `dd/MM/aaaa`;
  - sem conexão, os botões que alteram dados ficam desabilitados;
  - clique duplo barrado por ref, como na fase 1.
- Nenhuma regra nova sem estar em `docs/`: se um passo decidir algo novo, o mesmo commit atualiza a documentação.

## Review Focus

1. **Fronteira da data do saldo inicial (RN-03).** Uma movimentação no próprio dia do saldo inicial entra no saldo; a de um dia antes não entra, mas aparece na lista e nos totais do mês. Teste na Task 4.
2. **Virada do dia em Campo Grande.** Às 23:30 locais (03:30Z do dia seguinte), a data local de hoje é aceita e a data UTC, que já é "amanhã", é recusada (400 em `date`). Teste na Task 3.
3. **Edição que troca o tipo.** Uma despesa vira transferência: a categoria precisa ser enviada nula, o destino passa a ser obrigatório, e os saldos das três contas envolvidas ficam certos. Teste na Task 6.
4. **Categoria arquivada na edição.** Manter a categoria arquivada que a movimentação já usa é aceito. Trocar para outra categoria arquivada é recusado (400 em `categoryId`). Teste na Task 6.
5. **Lista com filtro de conta.**
   - Ela inclui as transferências em que a conta é destino.
   - Os totais ignoram transferências e canceladas.
   - Com 51 itens, a lista tem 2 páginas, e os totais cobrem as duas.

   Teste na Task 5.

---

### Task 1: Fuso padrão `America/Campo_Grande`

**Files:**
- Create: `backend/src/main/resources/db/migration/V6__fuso_campo_grande.sql`
- Modify: `backend/src/main/java/tech/brunobrito/gestorpessoal/tenant/domain/Tenant.java` (`DEFAULT_TIMEZONE`)
- Modify: `backend/src/test/java/tech/brunobrito/gestorpessoal/tenant/TenantTodayTest.java`, `user/api/MeControllerTest.java`, `account/AccountApiTest.java` (helper `today()`)
- Modify: `frontend/src/services/dates.ts`, `frontend/src/test/renderApp.tsx` (`TENANT.timezone`), `frontend/src/modules/accounts/accountFixtures.ts`, `AccountFormPage.test.tsx`
- Create: `frontend/src/services/dates.test.ts`

**Interfaces:**
- Produces: `Tenant.DEFAULT_TIMEZONE = "America/Campo_Grande"`; padrão da coluna `tenants.timezone` = `'America/Campo_Grande'`; `DEFAULT_TIMEZONE = 'America/Campo_Grande'` em `dates.ts`; `todayInCampoGrande()` em `accountFixtures.ts` (substitui `todayInSaoPaulo`).

- [ ] **Step 1: Write the failing tests**
  - `TenantTodayTest.todayUsesTenantTimezone`, com o tenant novo no fuso padrão de Campo Grande (UTC-4): `2026-12-07T03:30:00Z` → `2026-12-06`; `2026-12-07T04:30:00Z` → `2026-12-07`.
  - `MeControllerTest`: `$[0].timezone` = `America/Campo_Grande`.
  - `dates.test.ts`:
    - `todayIn usa Campo Grande por padrão`: com `vi.useFakeTimers(); vi.setSystemTime(new Date('2026-12-07T03:30:00Z'))`, `todayIn()` = `'2026-12-06'`;
    - `todayIn('America/Sao_Paulo')` = `'2026-12-07'`.
- [ ] **Step 2: Run to verify they fail**
  Run: `cd backend && ./mvnw -q test -Dtest='TenantTodayTest,MeControllerTest'` e `cd frontend && npx vitest run src/services/dates.test.ts`
  Expected: FAIL, porque o fuso ainda é `America/Sao_Paulo`.
- [ ] **Step 3: Implement**
  - `V6__fuso_campo_grande.sql`: `ALTER TABLE tenants ALTER COLUMN timezone SET DEFAULT 'America/Campo_Grande';` e `UPDATE tenants SET timezone = 'America/Campo_Grande' WHERE timezone = 'America/Sao_Paulo';`. Um comentário cita a decisão do usuário (architecture.md §10.3).
  - Trocar as constantes do backend e do frontend.
  - Trocar os helpers de "hoje" dos testes para Campo Grande (`AccountApiTest.today()`, `todayInCampoGrande()`, `TENANT.timezone`).
- [ ] **Step 4: Run to verify they pass**
  Run: `cd backend && ./mvnw -q test -Dtest='TenantTodayTest,MeControllerTest,AccountApiTest'` e `cd frontend && npx vitest run`
  Expected: PASS.
- [ ] **Step 5: Commit**: `feat: fuso padrão dos espaços America/Campo_Grande`.

### Task 2: Tabela `transactions`

**Files:**
- Create: `backend/src/main/resources/db/migration/V7__movimentacoes.sql`
- Test: `backend/src/test/java/tech/brunobrito/gestorpessoal/transaction/TransactionsTableTest.java`

**Interfaces:**
- Produces: a tabela `transactions` como em `database.md` §3.4, **sem** `import_fingerprint`.
  - Colunas e defaults: `id uuid DEFAULT uuidv7()`, `status DEFAULT 'POSTED'`, `created_at`/`updated_at DEFAULT now()`.
  - CHECKs:
    - tipo em `INCOME`, `EXPENSE`, `TRANSFER`;
    - status em `POSTED`, `CANCELED`;
    - `payment_method` nos 8 valores;
    - as quatro restrições do §3.4, mais `canceled_by` e `cancel_reason` obrigatórios quando cancelada, mais `amount > 0`.
  - FKs compostas `(tenant_id, financial_account_id)` e `(tenant_id, destination_account_id)` → `financial_accounts(tenant_id, id)`, e `(tenant_id, category_id)` → `categories(tenant_id, id)`, todas `NO ACTION` e não adiáveis.
  - `created_by` e `canceled_by` → `users(id)`.
  - `UNIQUE (tenant_id, id)` (constraint `transactions_tenant_id_key`).
  - Índices do §3.4, menos o de `import_fingerprint`.
  - RLS `ENABLE` + `FORCE` + política `tenant_isolation`, no padrão de `V5__contas.sql`.
  - **Sem** `GRANT DELETE`.

- [ ] **Step 1: Write the failing test**: `TransactionsTableTest extends IntegrationTest`.
  - **Preparação:** usuário via `newUser()`; conta e categoria inseridas por SQL dentro de `TenantContextHolder.runInTenant(tenant, () -> tx.executeWithoutResult(...))`.
  - **Casos:**
    - `transferShapeIsEnforced`: cada caso responde `23514`:
      - `TRANSFER` sem destino;
      - `INCOME` com destino;
      - `TRANSFER` com categoria;
      - `TRANSFER` com origem igual ao destino.
    - `amountMustBePositive`: `amount = 0` → `23514`.
    - `canceledNeedsDateAuthorAndReason`: cada caso responde `23514`:
      - `status = 'CANCELED'` sem `canceled_at`;
      - com `canceled_at`, mas sem `cancel_reason`.
    - `accountOfAnotherTenantIsRejected`: no contexto de A, uma conta de B → `23503`.
    - `tenantSeesOnlyItsOwnTransactions`: uma movimentação em A e outra em B; no contexto de A, a contagem é 1.
    - `insertingIntoAnotherTenantIsRejected`: no contexto de A, inserir com o `tenant_id` de B → `42501`.
    - `referencedAccountAndCategoryCannotBeDeleted`: apagar a conta ou a categoria usadas → `23503`.
    - `appCannotDeleteTransactions`: `delete from transactions` → `42501`.
- [ ] **Step 2: Run to verify it fails**
  Run: `cd backend && ./mvnw -q test -Dtest=TransactionsTableTest`
  Expected: FAIL com `relation "transactions" does not exist`.
- [ ] **Step 3: Write `V7__movimentacoes.sql`** com a interface acima. O comentário de cabeçalho cita `database.md` §3.4.
- [ ] **Step 4: Run to verify it passes**
  Run: `cd backend && ./mvnw -q test -Dtest='TransactionsTableTest,RlsCoverageTest,SchemaTest'`
  Expected: PASS.
- [ ] **Step 5: Commit**: `feat(db): tabela transactions com RLS`.

### Task 3: Módulo `transaction` — criar e consultar

**Files:**
- Create em `backend/src/main/java/tech/brunobrito/gestorpessoal/transaction/`:
  - `domain/TransactionType.java`, `domain/TransactionStatus.java`, `domain/PaymentMethod.java`, `domain/FinancialTransaction.java`
  - `infrastructure/FinancialTransactionRepository.java`
  - `application/TransactionService.java`, `TransactionCommand.java`, `TransactionResponse.java`, `TransactionException.java`
  - `api/TransactionController.java`, `api/TransactionRequest.java`
- Modify: `account/application/AccountService.java` + `account/infrastructure/FinancialAccountRepository.java` (`lockForMovement`), criar `account/application/AccountSummary.java`
- Modify: `category/application/CategoryService.java` (`findForMovement`), criar `category/application/CategorySummary.java`
- Modify: `backend/src/test/java/tech/brunobrito/gestorpessoal/ModuleBoundariesTest.java` (`transaction` entre os módulos esperados)
- Modify: `backend/src/test/java/tech/brunobrito/gestorpessoal/support/IntegrationTest.java`: mover para lá, como `protected`, o `whileRowIsHeld` de `AccountApiTest`, e apagar as cópias privadas.
- Test: `backend/src/test/java/tech/brunobrito/gestorpessoal/transaction/TransactionApiTest.java`

**Interfaces:**
- Consumes:
  - `AuditLog.record`;
  - `TenantContextHolder.require`;
  - `TenantService.today`;
  - `ApiException` com `fieldErrors`;
  - o helper `call(...)` de `IntegrationTest`.
- Produces:
  - `AccountService.lockForMovement(UUID id): Optional<AccountSummary>`:
    - `@Transactional(propagation = MANDATORY)`;
    - lê com `@Lock(PESSIMISTIC_READ)` (`FOR SHARE`) pelo método novo `FinancialAccountRepository.findByIdForShare(UUID)`, para que arquivar (que usa `FOR UPDATE`) e lançar esperem a vez;
    - `AccountSummary(UUID id, boolean active)`.
  - `CategoryService.findForMovement(UUID id): Optional<CategorySummary>`:
    - `@Transactional(propagation = MANDATORY)`;
    - `CategorySummary(UUID id, String type, boolean active)`, com `type` igual a `"INCOME"` ou `"EXPENSE"`, porque o enum de categoria é interno ao módulo.
  - **Domínio:**
    - `TransactionType {INCOME, EXPENSE, TRANSFER}`;
    - `TransactionStatus {POSTED, CANCELED}`;
    - `PaymentMethod {PIX, BOLETO, DEBIT_CARD, CREDIT_CARD, CASH, BANK_TRANSFER, AUTO_DEBIT, OTHER}`.
  - `TransactionCommand(TransactionType type, UUID accountId, UUID destinationAccountId, UUID categoryId, BigDecimal amount, LocalDate date, String description, PaymentMethod paymentMethod, String notes)`. `date` nulo significa hoje.
  - `TransactionResponse(UUID id, TransactionType type, TransactionStatus status, UUID accountId, UUID destinationAccountId, UUID categoryId, String amount, LocalDate date, String description, PaymentMethod paymentMethod, String notes, Instant canceledAt, String cancelReason)`.
  - `TransactionService`:
    - `TransactionResponse createTransaction(UUID userId, TransactionCommand c)`;
    - `TransactionResponse getTransaction(UUID id)`.
  - `FinancialTransactionRepository extends JpaRepository<FinancialTransaction, UUID>, JpaSpecificationExecutor<FinancialTransaction>`, com `findByIdForUpdate(UUID)` (`PESSIMISTIC_WRITE`).
  - **Rotas:**
    - `POST /api/v1/transactions` responde 201 com `Location`;
    - `GET /api/v1/transactions/{id}`;
    - o controller tira o `userId` de `@AuthenticationPrincipal Jwt` (como `MeController`).
  - **Validação na criação:**
    - trava as contas em ordem de id;
    - erro em campo para conta ou categoria inexistente, arquivada ou de tipo errado, e para forma inválida (destino em não transferência, categoria em transferência, destino igual à origem);
    - data no futuro;
    - todos os erros de campo juntos num só 400.
  - **Auditoria:** `CREATE` com `before = null` e `after` = snapshot (`type`, `accountId`, `destinationAccountId`, `categoryId`, `amount`, `date`, `description`, `paymentMethod`, `notes`).

Textos fixos:

| Situação | Status | `title` | `detail` / erro de campo |
|---|---|---|---|
| Não encontrada | 404 | Movimentação não encontrada | A movimentação não existe. |
| Validação | 400 | Dados inválidos | campos abaixo |

Erros de campo:

| Campo | Situação | Mensagem |
|---|---|---|
| `type` | ausente | Escolha o tipo da movimentação. |
| `accountId` | ausente | Escolha a conta. |
| `accountId` | inexistente | Conta não encontrada. |
| `accountId` | arquivada | Esta conta está arquivada. |
| `destinationAccountId` | ausente na transferência | Escolha a conta de destino. |
| `destinationAccountId` | igual à origem | Escolha uma conta diferente da de origem. |
| `destinationAccountId` | em receita ou despesa | Só transferências têm conta de destino. |
| `destinationAccountId` | inexistente ou arquivada | as mesmas mensagens de `accountId` |
| `categoryId` | ausente em receita ou despesa | Escolha a categoria. |
| `categoryId` | em transferência | Transferências não têm categoria. |
| `categoryId` | inexistente | Categoria não encontrada. |
| `categoryId` | arquivada | Esta categoria está arquivada. |
| `categoryId` | tipo errado | Escolha uma categoria de receita. / Escolha uma categoria de despesa. |
| `amount` | ausente | Informe o valor. |
| `amount` | ≤ 0 | O valor deve ser maior que zero. |
| `amount` | formato | Use até 13 dígitos e 2 casas decimais. |
| `date` | futura | A data não pode estar no futuro. |
| `description` | vazia | Informe a descrição. |
| `description` | > 255 | Use no máximo 255 caracteres. |
| `notes` | > 1000 | Use no máximo 1000 caracteres. |

O construtor compacto de `TransactionRequest` faz `trim()` de `description` e `notes`, e `notes` vazio vira `null`.

- [ ] **Step 1: Write the failing tests**: `TransactionApiTest extends IntegrationTest`.
  - **Preparação:** uma sessão `registerUser` + `tenantOf`; contas criadas pela API de contas; categorias da cópia padrão (buscar por `GET /categories`).
  - **Criação:**
    - `createsExpenseWithTodayAsDefaultDate`: 201, `Location`, `status` `POSTED`, `amount` `"230.00"`, `date` = hoje em Campo Grande;
    - `createsTransferBetweenTwoAccounts`: 201 com `destinationAccountId` e `categoryId` nulo;
    - `createAuditsWithUser`: `auditActions` = `[CREATE]`, e o `user_id` do registro é o do usuário.
  - **Validação:**
    - `rejectsCategoryOfOtherType`: despesa com categoria de receita → 400 em `errors.categoryId` = "Escolha uma categoria de despesa.";
    - `rejectsArchivedAccountAndCategory`: 400 em `errors.accountId` e `errors.categoryId`, na mesma resposta;
    - `rejectsAccountOfAnotherTenant`: 400 em `errors.accountId` = "Conta não encontrada.";
    - `rejectsTransferShapeErrors`, cada caso com 400 no campo indicado:
      - destino ausente;
      - destino igual à origem;
      - categoria em transferência;
      - destino em despesa.
    - `rejectsZeroAndNegativeAmounts`: `"0"` e `"-5"` → 400 em `errors.amount`.
    - `acceptsLocalTodayAndRejectsTomorrowAtNight` (Review Focus 2): `clock.set(Instant.parse("2026-12-08T03:30:00Z"))`; a data `2026-12-07` gera 201, e `2026-12-08` gera 400 em `errors.date`.
  - **Consulta:**
    - `getReturnsTransaction`: 200 com os mesmos campos;
    - `otherTenantGets404`: o GET por outro usuário responde 404.
  - **Concorrência:** `createWaitsForConcurrentArchive`. A transação presa por `whileRowIsHeld` faz `update financial_accounts set is_active = false where id = ?`. Enquanto ela segura a linha, o POST de uma despesa nessa conta espera. Quando ela grava, o POST responde 400 em `errors.accountId` = "Esta conta está arquivada.". Sem o `FOR SHARE`, ele responderia 201.
- [ ] **Step 2: Run to verify they fail**
  Run: `cd backend && ./mvnw -q test -Dtest=TransactionApiTest`
  Expected: FAIL de compilação, porque o módulo ainda não existe.
- [ ] **Step 3: Implement** as interfaces acima.
- [ ] **Step 4: Run to verify they pass**
  Run: `cd backend && ./mvnw -q test -Dtest='TransactionApiTest,AccountApiTest,CategoryApiTest,ModuleBoundariesTest'`
  Expected: PASS.
- [ ] **Step 5: Commit**: `feat(transaction): criar e consultar movimentações`.

### Task 4: Saldo atual com movimentações e categoria em uso

**Files:**
- Create: `account/application/AccountMovements.java`, `category/application/CategoryUsage.java`, `transaction/application/TransactionQueries.java`
- Modify: `account/application/AccountService.java` (`currentBalance`, `listAccounts`), `category/application/CategoryService.java` (`updateCategory`), `category/application/CategoryException.java` (`typeInUse`), `transaction/infrastructure/FinancialTransactionRepository.java` (consultas nativas)
- Test: `backend/src/test/java/tech/brunobrito/gestorpessoal/account/AccountBalanceTest.java`; casos novos em `CategoryApiTest` e `AccountApiTest`

**Interfaces:**
- Produces:
  - `AccountMovements.netEffects(Map<UUID, LocalDate> sinceByAccount): Map<UUID, BigDecimal>`:
    - devolve, para cada conta pedida, a soma dos efeitos das movimentações `POSTED` com `transaction_date >= since`;
    - os efeitos são: `INCOME` soma, `EXPENSE` subtrai; na `TRANSFER`, subtrai da origem e soma no destino;
    - conta sem movimentações dá `0.00`.

    Uma consulta só, com `unnest` dos arrays de ids e datas e `LEFT JOIN` em `transactions`.
  - `AccountService.currentBalance(account)` = saldo inicial + `netEffects`. `listAccounts` faz uma chamada só para todas as contas.
  - `CategoryUsage.isUsed(UUID categoryId): boolean`: existe movimentação com a categoria, mesmo cancelada.
  - `TransactionQueries` (`@Service` em `transaction.application`) implementa as duas interfaces. Ela não pode depender de `AccountService` nem de `CategoryService`, para não criar ciclo de beans.
  - `CategoryService.updateCategory`: tipo diferente com `isUsed` → `CategoryException.typeInUse()`: 409, `title` "Categoria em uso", `detail` "O tipo de uma categoria com movimentações não pode mudar.", `errors.type` = "Esta categoria já tem movimentações; o tipo não pode mudar.". O comentário da fase 1 sobre a RN-02 sai.

- [ ] **Step 1: Write the failing tests**
  - `AccountBalanceTest extends IntegrationTest` (via API):
    - `balanceAddsIncomeAndSubtractsExpense`: saldo inicial `"100.00"`, receita `"50.00"` e despesa `"30.00"` → `balance` `"120.00"` no GET da conta e na lista.
    - `transferMovesBetweenAccounts`: transferência `"40.00"` de A para B → A −40, B +40.
    - `canceledDoesNotCount`: cancelar por SQL (`update transactions set status='CANCELED', canceled_at=now(), canceled_by=?, cancel_reason='x'`) → o saldo volta. A API de cancelamento chega na Task 6.
    - `initialBalanceDateIsTheBoundary` (Review Focus 1): o saldo inicial tem data D; despesa em D conta, despesa em D−1 não conta.
    - `archiveNeedsZeroComputedBalance`: saldo inicial `"0.00"` + receita `"10.00"` → arquivar dá 409; com uma despesa `"10.00"` depois, arquivar dá 200.
  - `CategoryApiTest.typeCannotChangeOnceUsed`: categoria usada por despesa; o PUT com `type` `INCOME` dá 409 com `errors.type`. O PUT só com outro nome dá 200.
  - `AccountApiTest.accountWithTransactionsCannotBeDeleted` e `CategoryApiTest.categoryWithTransactionsCannotBeDeleted`: 409 "Conta em uso" / "Categoria em uso" com uma movimentação real.
- [ ] **Step 2: Run to verify they fail**
  Run: `cd backend && ./mvnw -q test -Dtest='AccountBalanceTest,CategoryApiTest,AccountApiTest'`
  Expected: FAIL. O saldo continua igual ao inicial, o tipo da categoria muda, e as exclusões já passam (as FKs são da Task 2), o que é o esperado só para elas.
- [ ] **Step 3: Implement** as interfaces acima.
- [ ] **Step 4: Run to verify they pass**
  Run: o mesmo comando, mais `ModuleBoundariesTest`.
  Expected: PASS.
- [ ] **Step 5: Commit**: `feat: saldo atual com movimentações e tipo de categoria em uso`.

### Task 5: Lista de movimentações com filtros, páginas e totais

**Files:**
- Create: `transaction/application/TransactionFilter.java`, `transaction/application/TransactionPage.java`, `transaction/infrastructure/TransactionSpecifications.java`
- Modify: `TransactionService.java` (`listTransactions`), `TransactionController.java` (`GET /api/v1/transactions`)
- Test: `backend/src/test/java/tech/brunobrito/gestorpessoal/transaction/TransactionListTest.java`

**Interfaces:**
- Produces:
  - `TransactionFilter(LocalDate from, LocalDate to, UUID accountId, UUID categoryId, TransactionType type, boolean includeCanceled)`. Todos são opcionais, e `accountId` casa com a origem ou com o destino.
  - `TransactionPage(List<TransactionResponse> items, int page, int size, long totalItems, int totalPages, Totals totals)`, com `record Totals(String income, String expense)`.
  - `TransactionService.listTransactions(TransactionFilter filter, int page, int size): TransactionPage`:
    - `page < 0` vira 0, e `size` fica entre 1 e 100 (padrão 50 no controller);
    - ordem: `transaction_date desc, created_at desc, id desc`;
    - os totais somam `INCOME` e `EXPENSE` `POSTED` que atendem aos filtros, em todas as páginas, ignorando `includeCanceled`.
  - Os parâmetros HTTP são `from`, `to`, `accountId`, `categoryId`, `type`, `includeCanceled`, `page` e `size`.

- [ ] **Step 1: Write the failing test**: `TransactionListTest extends IntegrationTest`.
  - `listsNewestFirstAndHidesCanceledByDefault`: três movimentações em datas diferentes, uma cancelada por SQL → 2 itens, a mais recente primeiro. Com `includeCanceled=true`, são 3.
  - `filtersByPeriodTypeAndCategory`: `from` e `to` inclusivos, `type=EXPENSE` e `categoryId`.
  - `accountFilterIncludesIncomingTransfers` (Review Focus 5): a transferência de A para B aparece no filtro de B.
  - `totalsIgnoreTransfersAndCanceled`: receita 100, despesa 30, transferência 40 e despesa cancelada 99 → `totals.income` `"100.00"`, `totals.expense` `"30.00"`.
  - `paginatesWithTotalsOverAllPages`: 51 despesas de `"1.00"` com `size=50` → página 0 com 50 itens, `totalPages` 2, `totalItems` 51 e `totals.expense` `"51.00"`; a página 1 tem 1 item.
  - `otherTenantSeesNothing`: a lista de outro usuário vem vazia.
- [ ] **Step 2: Run to verify it fails**
  Run: `cd backend && ./mvnw -q test -Dtest=TransactionListTest`
  Expected: FAIL (405 ou 404 no GET da coleção).
- [ ] **Step 3: Implement**: `Specification` para o filtro; `findAll(spec, PageRequest.of(page, size, sort))` para a página; consulta de critérios com `sum` de `case` para os totais.
- [ ] **Step 4: Run to verify it passes**
  Run: `cd backend && ./mvnw -q test -Dtest='TransactionListTest,TransactionApiTest'`
  Expected: PASS.
- [ ] **Step 5: Commit**: `feat(transaction): lista com filtros, páginas e totais`.

### Task 6: Editar e cancelar

**Files:**
- Create: `transaction/api/CancelRequest.java`
- Modify: `FinancialTransaction.java` (`update`, `cancel`), `TransactionService.java`, `TransactionException.java`, `TransactionController.java`
- Test: `backend/src/test/java/tech/brunobrito/gestorpessoal/transaction/TransactionChangeTest.java`

**Interfaces:**
- Produces:
  - `TransactionService.updateTransaction(UUID id, TransactionCommand c): TransactionResponse`:
    - trava a movimentação (`findByIdForUpdate`);
    - se ela está cancelada → 409;
    - trava em `FOR SHARE`, em ordem de id, as contas atuais e as novas; uma conta atual arquivada → 409;
    - valida o corpo como na criação, exceto que manter a mesma `categoryId` arquivada é aceito;
    - audita `UPDATE` com o snapshot antes e depois.
  - `TransactionService.cancelTransaction(UUID id, UUID userId, String reason): TransactionResponse`:
    - trava a movimentação;
    - já cancelada → 409;
    - trava as contas e recusa se alguma estiver arquivada (409);
    - grava `CANCELED`, `canceled_at` (instante do `Clock`), `canceled_by` e `cancel_reason`;
    - audita `CANCEL` com `before {"status":"POSTED"}` e `after {"status":"CANCELED","cancelReason":...}`.
  - **Rotas:**
    - `PUT /api/v1/transactions/{id}` (corpo igual ao da criação);
    - `POST /api/v1/transactions/{id}/cancel`, com corpo `CancelRequest(String reason)`: `@NotBlank` "Informe o motivo." e `@Size(max = 255)` "Use no máximo 255 caracteres.", com `trim()`.

Textos fixos:

| Situação | Status | `title` | `detail` |
|---|---|---|---|
| Editar cancelada | 409 | Movimentação cancelada | Uma movimentação cancelada não pode ser alterada. |
| Cancelar cancelada | 409 | Movimentação cancelada | Esta movimentação já foi cancelada. |
| Conta arquivada envolvida | 409 | Conta arquivada | Reative a conta para alterar as movimentações dela. |

- [ ] **Step 1: Write the failing test**: `TransactionChangeTest extends IntegrationTest`.
  - **Edição:**
    - `updateReplacesFieldsAndAudits`: o novo valor, a nova data e a nova descrição aparecem no GET; `auditActions` = `[CREATE, UPDATE]`; o `changes.before.amount` é o antigo.
    - `expenseBecomesTransfer` (Review Focus 3): uma despesa de A vira transferência de A para C, com `categoryId: null` → 200. Os saldos de A, B (sem relação) e C ficam certos. Com `categoryId` ainda preenchido, a resposta é 400 em `errors.categoryId`.
    - `archivedCategoryCanStayButNotBeChosen` (Review Focus 4): a categoria da movimentação é arquivada; o PUT mantendo-a dá 200, e o PUT trocando para outra categoria arquivada dá 400 em `errors.categoryId`.
  - **Cancelamento:**
    - `cancelRemovesFromBalanceAndAudits`: o saldo volta; a resposta traz `status` `CANCELED`, `canceledAt` e `cancelReason`; `auditActions` termina em `CANCEL`.
    - `cancelNeedsReason`: `reason` `"  "` → 400 em `errors.reason`.
  - **Recusas:**
    - `canceledCannotBeEditedOrCanceledAgain`: 409, com os dois textos acima.
    - `archivedAccountLocksItsTransactions`: uma movimentação de saldo zero, numa conta arquivada (receita de 10 e despesa de 10; arquivar; tentar editar ou cancelar a despesa) → 409 "Conta arquivada". O saldo continua 0.
    - `otherTenantGets404OnChange`: PUT e cancelamento de outro usuário → 404.
  - **Concorrência:** `concurrentCancelWaitsAndSecondIsRejected`. A transação presa por `whileRowIsHeld` faz `update transactions set status='CANCELED', canceled_at=now(), canceled_by=?, cancel_reason='outra aba' where id = ?`. O cancelamento pela API espera e, quando a outra grava, responde 409 "Movimentação cancelada". O motivo gravado continua o da outra aba.
- [ ] **Step 2: Run to verify it fails**
  Run: `cd backend && ./mvnw -q test -Dtest=TransactionChangeTest`
  Expected: FAIL (405 nas rotas novas).
- [ ] **Step 3: Implement** as interfaces acima.
- [ ] **Step 4: Run the whole backend suite**
  Run: `cd backend && ./mvnw -q verify`
  Expected: PASS.
- [ ] **Step 5: Commit**: `feat(transaction): editar e cancelar movimentações`.

### Task 7: Frontend — serviço e tela `/movimentacoes`

**Files:**
- Modify: `frontend/src/services/types.ts`, `frontend/src/services/dates.ts` (+ `dates.test.ts`)
- Create: `frontend/src/services/transactionApi.ts`
- Create em `frontend/src/modules/transactions/`: `transactionTypes.ts`, `TransactionsPage.tsx`, `Transactions.module.css`, `transactionFixtures.ts`, `TransactionsPage.test.tsx`
- Modify: `frontend/src/App.tsx` (rotas `movimentacoes`, `movimentacoes/nova`, `movimentacoes/:id`; as duas últimas apontam para a Task 8, com um componente provisório só se a Task 8 ainda não existir), `frontend/src/layouts/AppLayout.tsx` (link "Movimentações"), `frontend/src/modules/accounts/AccountFormPage.tsx` (link "Ver movimentações" na edição → `/movimentacoes?conta=<id>`)
- Test: o teste de links do `AppLayout` e o `AccountFormPage.test.tsx` ganham um caso cada.

**Interfaces:**
- Produces:
  - Em `types.ts`:
    - `TransactionType = 'INCOME' | 'EXPENSE' | 'TRANSFER'`;
    - `TransactionStatus = 'POSTED' | 'CANCELED'`;
    - `PaymentMethod` (os 8 valores);
    - `Transaction` (os campos de `TransactionResponse`; os opcionais como `string | null`);
    - `TransactionInput { type; accountId; destinationAccountId: string | null; categoryId: string | null; amount; date?; description; paymentMethod: PaymentMethod | null; notes: string | null }`;
    - `TransactionFilters { from?; to?; accountId?; categoryId?; type?; includeCanceled?; page?; size? }`;
    - `TransactionPage { items; page; size; totalItems; totalPages; totals: { income: string; expense: string } }`.
  - `createTransactionApi(client)`, com `listTransactions(filters)` (monta a query string só com os filtros definidos), `getTransaction(id)`, `createTransaction(input)`, `updateTransaction(id, input)` e `cancelTransaction(id, reason)`.
  - Em `dates.ts`:
    - `currentMonthIn(timeZone?: string): string` (`'2026-12'`);
    - `monthRange(month): { from: string; to: string }` (do primeiro ao último dia do mês);
    - `shiftMonth(month, delta): string`;
    - `formatMonth(month): string` (`'dezembro de 2026'`);
    - `formatDate(isoDate): string` (`'07/12/2026'`, sem passar por `Date`, para não sofrer com o fuso).
  - Em `transactionTypes.ts`:
    - `TRANSACTION_TYPE_LABELS` (Despesa, Receita, Transferência);
    - `PAYMENT_METHOD_LABELS` (Pix, Boleto, Cartão de débito, Cartão de crédito, Dinheiro, Transferência bancária, Débito automático, Outro);
    - `PAYMENT_METHOD_OPTIONS`: todos menos `CREDIT_CARD`, na ordem do §10.3;
    - `transactionTypeFromQuery(value): TransactionType | null`.
  - **Tela `/movimentacoes`:**
    - **Estado na URL:** `mes`, `conta`, `categoria`, `tipo` e `canceladas=1`. Sem `mes`, vale o mês atual no fuso do espaço.
    - **Topo:**
      - título "Movimentações" e o link "Nova movimentação" → `/movimentacoes/nova`;
      - navegação com os botões `aria-label` "Mês anterior" e "Próximo mês" (o segundo desabilitado no mês atual) e o rótulo `formatMonth`;
      - o resumo "Receitas", "Despesas" e "Resultado", com os totais da API.
    - **Filtros:** `SelectField` "Conta", "Categoria" e "Tipo", com as opções "Todas" / "Todos", e a caixa "Mostrar canceladas". As contas e categorias arquivadas também aparecem no filtro.
    - **Lista:** `ul` com `aria-label` "Movimentações do mês". Cada item é um link para `/movimentacoes/:id` com:
      - a data (`formatDate`) e a descrição;
      - a categoria (`CategoryIcon` na cor dela + nome) ou, na transferência, "Origem → Destino";
      - o nome da conta;
      - o valor: `+ R$ …` (classe positiva) na receita, `− R$ …` (U+2212, classe negativa) na despesa, sem sinal na transferência;
      - na cancelada, a classe riscada e a etiqueta "Cancelada".
    - **Vazio:** "Nenhuma movimentação neste mês.".
    - **Paginação:** o botão "Carregar mais" aparece quando `page + 1 < totalPages` e acrescenta a página seguinte sem perder as já carregadas. Mudar filtro ou mês recomeça da página 0.
    - **Dados:** contas e categorias carregadas com as APIs da fase 1, junto da primeira página.

- [ ] **Step 1: Write the failing tests**
  - `dates.test.ts`:
    - `monthRange('2026-02')` = `{ from: '2026-02-01', to: '2026-02-28' }`;
    - `shiftMonth('2026-01', -1)` = `'2025-12'`;
    - `formatMonth('2026-12')` = `'dezembro de 2026'`;
    - `formatDate('2026-12-07')` = `'07/12/2026'`.
  - `TransactionsPage.test.tsx` (`renderApp('/movimentacoes?mes=2026-12', handler)` com fixtures):
    - pede `from=2026-12-01&to=2026-12-31`;
    - mostra Receitas, Despesas e Resultado formatados;
    - mostra a linha da despesa com "− R$ 230,00" e a da transferência com "Nubank → Carteira";
    - a cancelada só aparece, com "Cancelada", depois de marcar "Mostrar canceladas", que pede `includeCanceled=true`;
    - "Mês anterior" pede `from=2026-11-01`;
    - escolher a conta põe `conta=` na URL e `accountId=` no pedido;
    - "Carregar mais" pede `page=1` e mantém as linhas da página 0.
  - `AppLayout`: o link "Movimentações" aponta para `/movimentacoes`. `AccountFormPage`: na edição, "Ver movimentações" aponta para `/movimentacoes?conta=a1`.
- [ ] **Step 2: Run to verify they fail**
  Run: `cd frontend && npx vitest run src/services/dates.test.ts src/modules/transactions src/layouts src/modules/accounts`
  Expected: FAIL.
- [ ] **Step 3: Implement** as interfaces acima.
- [ ] **Step 4: Run to verify they pass**
  Run: `cd frontend && npx vitest run && npm run lint && npx tsc -b`
  Expected: PASS, sem avisos.
- [ ] **Step 5: Commit**: `feat(frontend): tela de movimentações`.

### Task 8: Frontend — formulário, cancelamento e atalhos

**Files:**
- Create: `frontend/src/modules/transactions/TransactionFormPage.tsx`, `TransactionFormPage.test.tsx`
- Modify: `frontend/src/App.tsx` (rotas definitivas), `frontend/src/pages/HomePage.tsx` (+ teste), `Transactions.module.css`

**Interfaces:**
- Consumes: `createTransactionApi`, `transactionTypes.ts`, `formatDate`, `todayIn`, `parseMoneyInput`, `formatMoneyInput`, `ConfirmAction` (se servir), `SelectField`, `FormField` e os padrões de ref e de `online` do `AccountFormPage`.
- Produces:
  - **Tipo:** grupo de rádio "Tipo" no topo, com Despesa, Receita e Transferência. O padrão é Despesa; `?tipo=` pré-seleciona na criação. Trocar o tipo limpa a categoria.
  - **Campos:**
    - "Valor" (`inputMode="decimal"`, sem opção de negativo);
    - "Data" (`type=date`, `max` = hoje no fuso do espaço, padrão hoje);
    - "Conta", ou "De" e "Para" na transferência;
    - "Categoria", com só as ativas do tipo; na edição, a categoria atual também aparece mesmo arquivada;
    - "Descrição";
    - "Meio de pagamento", com a opção "Não informado" e as `PAYMENT_METHOD_OPTIONS`; na edição de uma movimentação com `CREDIT_CARD`, essa opção também aparece;
    - "Observações" (`textarea`).
  - **Contas nos campos:** só as ativas.
  - **Sem conta ativa:** o texto "Crie uma conta antes de lançar movimentações." e o link "Criar conta" → `/contas/nova`.
  - **Aviso da data:** quando a data é anterior ao `initialBalanceDate` da conta escolhida (na transferência, de qualquer uma das duas), aparece o texto "Esta data é anterior ao saldo inicial da conta (dd/MM/aaaa). A movimentação fica no histórico e não altera o saldo atual.".
  - **Validação no cliente:** as mensagens da tabela da Task 3, mais "Use um valor como 1.234,56." para valor ilegível. Com erro, nada é enviado.
  - **Depois de salvar ou cancelar:** volta para `/movimentacoes?mes=<aaaa-mm da data>`. Os erros de campo da API aparecem sob os campos.
  - **Edição (`/movimentacoes/:id`):**
    - título "Editar movimentação";
    - a seção "Cancelar movimentação": o botão revela o `textarea` "Motivo do cancelamento" e o botão "Confirmar cancelamento". Motivo vazio gera o erro "Informe o motivo.".
  - **Cancelada:** título "Movimentação cancelada", campos só para leitura, o texto "Cancelada em dd/MM/aaaa. Motivo: …" e nenhum botão de salvar.
  - **Visão geral:** com ao menos uma conta ativa, os links "Nova despesa", "Nova receita" e "Transferir" → `/movimentacoes/nova?tipo=EXPENSE|INCOME|TRANSFER`.
  - **Sem conexão:** salvar e cancelar ficam desabilitados. O ref barra o segundo envio.

- [ ] **Step 1: Write the failing tests**: `TransactionFormPage.test.tsx`.
  - **Criação:**
    - `cria despesa`: preenche "230,00", a conta e a categoria → POST com `{ type: 'EXPENSE', amount: '230.00', categoryId, destinationAccountId: null, date: hoje }` e volta para a lista do mês.
    - `transferência esconde categoria e pede destino diferente`: com origem igual ao destino, aparece o erro "Escolha uma conta diferente da de origem." e nada é enviado.
    - `?tipo=INCOME pré-seleciona Receita e só lista categorias de receita`.
  - **Validação no cliente:**
    - `valor negativo ou zero é recusado sem requisição`: "-50" e "0,00" geram o erro "O valor deve ser maior que zero.".
    - `avisa quando a data é anterior ao saldo inicial`.
  - **Edição e cancelamento:**
    - `edita e envia PUT`.
    - `cancela com motivo`: "Cancelar movimentação", motivo e "Confirmar cancelamento" → POST `/cancel` com `{ reason }`. Motivo vazio gera o erro, sem requisição.
    - `cancelada fica só para leitura`.
  - **Proteções:**
    - `sem conta ativa mostra atalho para criar conta`.
    - `clique duplo envia uma vez só` (com `delayed()`).
  - `HomePage.test.tsx`: os três atalhos com os `href` certos.
- [ ] **Step 2: Run to verify they fail**
  Run: `cd frontend && npx vitest run src/modules/transactions src/pages/HomePage.test.tsx`
  Expected: FAIL.
- [ ] **Step 3: Implement** as interfaces acima.
- [ ] **Step 4: Run to verify they pass**
  Run: `cd frontend && npx vitest run && npm run lint && npx tsc -b && npm run build`
  Expected: PASS.
- [ ] **Step 5: Commit**: `feat(frontend): formulário de movimentação, cancelamento e atalhos`.
