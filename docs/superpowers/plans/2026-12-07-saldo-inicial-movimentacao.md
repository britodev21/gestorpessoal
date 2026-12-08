# Saldo inicial como movimentação — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** O saldo inicial sai do cadastro da conta e vira uma movimentação de tipo próprio (`OPENING_BALANCE`), visível na lista e fora de receitas e despesas.

**Architecture:** Novo valor no enum `TransactionType` e regras próprias no `TransactionService`. O saldo da conta passa a ser calculado só a partir de `transactions`: a data do saldo inicial não cancelado é o corte (RN-03). O módulo de contas pergunta saldo e saldo inicial por `AccountMovements.positions` (implementado por `TransactionQueries`), e perde as colunas `initial_balance*`. No frontend, o formulário de movimentação ganha um modo "Saldo inicial", aberto logo depois de criar a conta.

**Tech Stack:** Java 21, Spring Boot 4.2, Flyway, PostgreSQL 18 (RLS), React 19 + Vite + TypeScript, Vitest + RTL.

**Spec:** `docs/architecture.md` §10.3 "Ajuste: saldo inicial como movimentação" e §12 itens 47–53; `docs/business-rules.md` RN-01, RN-03, RN-04, RN-70; `docs/database.md` §3.3, §3.4 e §6.

## Global Constraints

- Tipo `OPENING_BALANCE`; rótulo na tela "Saldo inicial"; descrição gravada sempre "Saldo inicial".
- Valor do saldo inicial: qualquer valor com até 13 dígitos e 2 casas (zero e negativo valem). Outros tipos: `> 0`, com a mensagem "O valor deve ser maior que zero." no campo `amount`.
- Descrição: obrigatória fora do saldo inicial ("Informe a descrição."); ignorada no saldo inicial.
- 409 do segundo saldo inicial: título "Saldo inicial já informado", detalhe "Esta conta já tem saldo inicial. Edite o que existe ou cancele-o antes de informar outro."
- Erros 400 do saldo inicial: `categoryId` "O saldo inicial não tem categoria."; `destinationAccountId` "Só transferências têm conta de destino." (a mensagem que já existe); `paymentMethod` "O saldo inicial não tem meio de pagamento."; `type` "O tipo do saldo inicial não muda." (de saldo inicial para outro) e "Uma movimentação não vira saldo inicial." (de outro para saldo inicial); `accountId` "O saldo inicial não muda de conta.".
- Resposta da conta: `id`, `name`, `type`, `balance`, `active`, `openingBalance` (`{ transactionId, amount, date }` ou `null`). O corpo de criação e edição tem só `name` e `type`.
- Rota do formulário: `/movimentacoes/nova?tipo=OPENING_BALANCE&conta=<id>`.
- Textos da tela:
  - formulário: título "Saldo inicial" (cancelado: "Saldo inicial cancelado"); campos "Valor", "Saldo negativo" e "Saldo em";
  - dica: "O saldo no início desse dia. O que for lançado antes dessa data fica só no histórico e não muda o saldo.";
  - link "Agora não" (para `/contas`); conta com saldo inicial: "Esta conta já tem saldo inicial." e o link "Ver saldo inicial"; conta inexistente ou arquivada: "Conta não encontrada ou arquivada." e o link "Voltar para contas";
  - página da conta: o bloco "Saldo inicial", com "Não informado." e os links "Ver saldo inicial" e "Informar saldo inicial";
  - filtro da lista: "Saldo inicial".
- Commits em pt-BR, um por passo lógico, com push (memória do usuário). Nada no `main`.

## Review Focus

1. **Saldo inicial cancelado e outro informado depois:** só o não cancelado é o corte e entra no saldo.
2. **Data do saldo inicial editada para trás ou para frente:** movimentações entram ou saem do histórico, e o saldo muda de acordo.
3. **Transferência entre contas com cortes diferentes:** cada conta usa o próprio corte. Uma transferência antes do corte do destino e depois do corte da origem conta só na origem.
4. **Saldo inicial de conta arquivada:** não pode ser editado nem cancelado (409), como as outras movimentações.
5. **Migração V9:** o saldo de toda conta existente (ativa, arquivada, com saldo zero) é o mesmo antes e depois. Verificar no banco de desenvolvimento.

Os testes que cobrem cada item: 1 e 2 → `AccountBalanceTest` (Task 2); 3 → `transferUsesEachAccountsOwnBoundary` (Task 2); 4 → `openingOfArchivedAccountIsLocked` (Task 1); 5 → verificação no fumaça (final).

---

### Task 1: Tipo "Saldo inicial" nas movimentações (V8)

**Files:**
- Create: `backend/src/main/resources/db/migration/V8__saldo_inicial_movimentacao.sql`
- Create: `backend/src/main/java/tech/brunobrito/gestorpessoal/transaction/api/MovementShape.java`, `MovementShapeValidator.java`
- Modify: `transaction/domain/TransactionType.java`, `transaction/api/TransactionRequest.java`, `transaction/application/TransactionService.java`, `transaction/application/TransactionException.java`, `transaction/infrastructure/AccountEffectsQuery.java`
- Test: `backend/src/test/java/tech/brunobrito/gestorpessoal/transaction/TransactionsTableTest.java`, `transaction/OpeningBalanceTest.java` (novo), `support/Movements.java`

**Interfaces:**
- Produces:
  - `TransactionType.OPENING_BALANCE`;
  - `Movements.opening(String accountId, String amount)`: corpo com `type=OPENING_BALANCE`, sem descrição; usar `on(...)` para a data;
  - `TransactionException.openingAlreadyExists()` (409).

- [ ] **Step 1: Testes da tabela (falham).** Em `TransactionsTableTest`:
  - `openingBalanceAcceptsZeroAndNegative`: insere `OPENING_BALANCE` com `amount` `0.00` e `-10.00`; as duas passam.
  - `openingBalanceHasNoCategoryNorPaymentMethod`: com categoria ou com `payment_method`, viola o CHECK (23514).
  - `oneOpeningBalancePerAccount`: o segundo `POSTED` na mesma conta viola o índice (23505); depois de cancelar o primeiro, o segundo passa.
  - `otherTypesStillNeedPositiveAmount`: `EXPENSE` com `0.00` viola o CHECK.
- [ ] **Step 2:** `./mvnw -q test -Dtest=TransactionsTableTest`. Expected: os 4 novos falham (tipo recusado pelo CHECK).
- [ ] **Step 3: Escrever V8.**
  - Trocar `transactions_type_check` para incluir `OPENING_BALANCE`.
  - Trocar `transactions_amount_check` por `CHECK (amount > 0 OR transaction_type = 'OPENING_BALANCE')`.
  - Novo `transactions_opening_balance_shape_check`: `CHECK (transaction_type <> 'OPENING_BALANCE' OR (category_id IS NULL AND payment_method IS NULL))`.
  - Novo `CREATE UNIQUE INDEX transactions_opening_balance_key ON transactions (tenant_id, financial_account_id) WHERE transaction_type = 'OPENING_BALANCE' AND status = 'POSTED'`.
- [ ] **Step 4:** rodar de novo. Expected: PASS.
- [ ] **Step 5: Testes da API (falham).** Em `OpeningBalanceTest`, contas criadas com `initialBalance` `0.00` (o campo ainda existe nesta task):
  - `createsOpeningWithFixedDescriptionAndAudit`: POST `opening(conta, "-150.50")` com descrição "qualquer". Responde 201 com `type` `OPENING_BALANCE`, `amount` `-150.50`, `description` "Saldo inicial", `categoryId` nulo; auditoria `CREATE`.
  - `openingRejectsCategoryDestinationAndPaymentMethod`: os três erros de campo juntos, com os textos das Global Constraints.
  - `secondOpeningIsConflict`: o segundo POST na mesma conta → 409 com o título "Saldo inicial já informado". Depois de cancelar o primeiro, o segundo responde 201.
  - `concurrentOpeningIsConflict`: `whileRowIsHeld` insere um saldo inicial na conta pela outra transação. O POST concorrente fica bloqueado no índice e responde 409, não 500.
  - `openingKeepsTypeAndAccount`:
    - PUT do saldo inicial com `type` `EXPENSE` → 400 em `type` ("O tipo do saldo inicial não muda.");
    - com outra conta → 400 em `accountId`;
    - PUT de uma despesa com `type` `OPENING_BALANCE` → 400 em `type` ("Uma movimentação não vira saldo inicial.");
    - PUT do saldo inicial com outro valor e outra data → 200.
  - `openingOfArchivedAccountIsLocked`: o saldo inicial de uma conta arquivada não pode ser editado nem cancelado (409 "Conta arquivada"). Para arquivar, a conta precisa de saldo zero, então o saldo inicial do teste é `0.00`.
  - `totalsAndFilterTreatOpeningApart`: num mês com saldo inicial de 1000 e despesa de 30:
    - os totais da lista são `income` `0.00` e `expense` `30.00`;
    - `type=OPENING_BALANCE` lista só o saldo inicial.
  - `balanceCountsOpening`: conta com `initialBalance` `0.00` e saldo inicial de `100.00` → saldo `100.00`.
  - `expenseStillNeedsPositiveAmountAndDescription`: `EXPENSE` com `amount` `0.00` e sem descrição → 400 com os dois erros juntos.
- [ ] **Step 6:** `./mvnw -q test -Dtest=OpeningBalanceTest`. Expected: FAIL. Antes do enum, o tipo nem é desserializado: 400 em `type`.
- [ ] **Step 7: Implementar.**
  - **Enum:** `OPENING_BALANCE` em `TransactionType`.
  - **Validação de forma (`TransactionRequest`):** tirar `@DecimalMin` e `@NotBlank`, e anotar o record com `@MovementShape`. O validador de classe acrescenta violações nos nós `amount` e `description`, para tipo nulo ou diferente de `OPENING_BALANCE` (valor `null` fica para o `@NotNull`). Assim o 400 junta todos os erros, como hoje.
  - **`TransactionService.validate`:**
    - no saldo inicial: erros em `categoryId`, `destinationAccountId` e `paymentMethod` quando vierem; a conta precisa existir e estar ativa;
    - na edição (com a movimentação atual): erros de `type` e de `accountId` conforme as Global Constraints.
  - **Gravação:** a descrição gravada é "Saldo inicial". Antes de salvar um saldo inicial (criar), `repository.existsPostedOpening(accountId)` → 409. O `saveAndFlush` captura `DataIntegrityViolationException` com `transactions_opening_balance_key` na mensagem → 409 (corrida).
  - **Saldo (`AccountEffectsQuery`):** `OPENING_BALANCE` soma o valor com sinal, como a receita.
- [ ] **Step 8:** `./mvnw -q test -Dtest='OpeningBalanceTest,TransactionApiTest,TransactionChangeTest,TransactionListTest,TransactionsTableTest'`. Expected: PASS.
- [ ] **Step 9: Commit** `feat: saldo inicial como tipo de movimentação`.

### Task 2: O saldo parte do saldo inicial; conta sem campos de saldo (V9)

**Files:**
- Create: `backend/src/main/resources/db/migration/V9__saldo_inicial_sai_da_conta.sql`
- Create: `account/application/AccountPosition.java`, `account/application/OpeningBalance.java`
- Modify:
  - `account/domain/FinancialAccount.java`, `account/application/{AccountCommand,AccountResponse,AccountService,AccountException,AccountMovements}.java`, `account/api/AccountRequest.java`;
  - `transaction/application/TransactionQueries.java`;
  - `transaction/infrastructure/AccountEffectsQuery.java` → renomear para `AccountPositionsQuery.java`.
- Test: `account/AccountBalanceTest.java` (reescrito), `account/AccountApiTest.java`, `account/FinancialAccountsTableTest.java`, os helpers de conta de `CategoryApiTest`, `TransactionApiTest`, `TransactionChangeTest`, `TransactionListTest`, `OpeningBalanceTest`

**Interfaces:**
- Consumes: `TransactionType.OPENING_BALANCE`, `Movements.opening` (Task 1).
- Produces:
  - `record OpeningBalance(UUID transactionId, BigDecimal amount, LocalDate date)`;
  - `record AccountPosition(BigDecimal balance, OpeningBalance opening /* null sem saldo inicial */)`;
  - `AccountMovements.positions(Collection<UUID> accountIds)`, que devolve `Map<UUID, AccountPosition>` (toda conta pedida aparece; sem movimentações, saldo zero e saldo inicial nulo);
  - `AccountResponse(UUID id, String name, AccountType type, String balance, boolean active, OpeningBalanceView openingBalance)`, com `OpeningBalanceView(UUID transactionId, String amount, LocalDate date)` aninhado.

- [ ] **Step 1: Testes (falham).** Reescrever `AccountBalanceTest`, com contas criadas só com nome e tipo e saldo inicial por `opening(...)`:
  - `balanceStartsAtOpening`: saldo inicial de 100, receita de 50 e despesa de 30 → 120, no GET da conta e na lista.
  - `withoutOpeningEveryMovementCounts`: despesa de 20 há 10 dias, sem saldo inicial → −20.
  - `openingDateIsTheBoundary`: saldo inicial de 100 em D, despesa de 10 em D e de 20 em D−1 → 90. Mudar a data do saldo inicial para D−1 (PUT) → 70.
  - `canceledOpeningLeavesNoBoundary`: no caso anterior, cancelar o saldo inicial → −30; informar outro, de 50 em D → 40.
  - `transferUsesEachAccountsOwnBoundary`: origem com corte em D−5 e destino em D. Transferência de 40 em D−2 → a origem perde 40 e o destino não muda.
  - `transferMovesBetweenAccounts` e `archiveNeedsZeroComputedBalance`: os mesmos de hoje, adaptados.
- [ ] **Step 2: Mais testes (falham).** Em `AccountApiTest`:
  - remover os testes do saldo inicial no corpo (`createsAccountWithTodayAsDefaultDate`, `acceptsNegativeInitialBalance`, `rejectsFutureInitialBalanceDate`, `updateAuditsOnlyInitialBalanceChanges`, os casos de `initialBalance` em `rejectsInvalidInput`);
  - `accountResponseShowsOpeningBalance`: a conta nova vem com `openingBalance` nulo e `balance` `0.00`; depois do saldo inicial, `transactionId`, `amount` e `date` batem;
  - `accountWithOpeningBalanceCannotBeDeleted`: 409, mesmo com o saldo inicial cancelado.

  Em `FinancialAccountsTableTest`, as colunas `initial_balance*` não existem mais (consulta em `information_schema.columns`).
- [ ] **Step 3:** `./mvnw -q test -Dtest='AccountBalanceTest,AccountApiTest,FinancialAccountsTableTest'`. Expected: FAIL (`openingBalance` ausente, colunas presentes).
- [ ] **Step 4: Escrever V9.**
  - Num bloco `DO`, percorrer `tenants`. Para cada um, `set_config('app.current_tenant', id::text, true)` (o RLS forçado vale para o dono). Inserir em `transactions` um `OPENING_BALANCE` por conta:
    - `amount`, `transaction_date` e `created_at` vindos de `initial_balance`, `initial_balance_date` e `created_at` da conta;
    - `description` "Saldo inicial";
    - `created_by`: o `user_id` do membro `OWNER` do tenant (o mais antigo, se houver mais de um).
  - Depois do laço, `set_config('app.current_tenant', '', true)`.
  - Por fim, `ALTER TABLE financial_accounts DROP COLUMN initial_balance, DROP COLUMN initial_balance_date`.
- [ ] **Step 5: Implementar.**
  - **Entidade e API da conta:** tirar os campos de `FinancialAccount`, `AccountCommand`, `AccountRequest` e `AccountResponse`. Em `AccountService`, apagar a data do saldo inicial e a auditoria `UPDATE_INITIAL_BALANCE`. Em `AccountException`, apagar `futureInitialBalanceDate`.
  - **Saldo:** `listAccounts` e `toResponse` usam `positions`, a lista numa chamada só; `archiveAccount` usa `positions(...).balance()`.
  - **Consulta das posições (`AccountPositionsQuery.positions(UUID[])`), numa consulta só:**
    - `unnest(?::uuid[])`;
    - `LEFT JOIN` no saldo inicial `POSTED` da conta;
    - soma dos efeitos com data ≥ a data dele (sem ele, todas), com `OPENING_BALANCE` e `INCOME` em +, `EXPENSE` em −, e `TRANSFER` − na origem e + no destino.
- [ ] **Step 6: Helpers dos outros testes.** Contas criadas sem `initialBalance`. Onde o teste precisava de saldo, usar `opening(...)`, em `TransactionChangeTest.account(s, name, initialBalance)` por exemplo.
- [ ] **Step 7:** `./mvnw -q verify > $WS/verify-t2.log`. Expected: BUILD SUCCESS, sem falhas.
- [ ] **Step 8: Commit** `feat: saldo da conta parte do saldo inicial e a conta perde os campos de saldo`.

### Task 3: Frontend — conta sem saldo inicial e bloco "Saldo inicial"

**Files:**
- Modify: `frontend/src/services/types.ts`, `modules/accounts/accountFixtures.ts`, `modules/accounts/AccountFormPage.tsx`, `modules/transactions/TransactionFormPage.tsx` (aviso da data)
- Test: `modules/accounts/AccountFormPage.test.tsx`, `modules/transactions/TransactionFormPage.test.tsx` (o teste do aviso)

**Interfaces:**
- Produces:
  - `interface OpeningBalance { transactionId: string; amount: string; date: string }`;
  - `Account.openingBalance: OpeningBalance | null` (sai `initialBalance` e `initialBalanceDate`);
  - `AccountInput { name; type }`;
  - `TransactionType` com `'OPENING_BALANCE'`;
  - fixtures: `nubank` com saldo inicial (`t0`, `2000.00`, `2026-12-01`), `carteira` com saldo inicial (`t5`, `-150.50`, `2026-12-01`), `bancoAntigo` sem.

- [ ] **Step 1: Testes (falham).** Em `AccountFormPage.test.tsx`:
  - `creates an account and opens its opening balance`: POST só com `name` e `type`; navega para `/movimentacoes/nova?tipo=OPENING_BALANCE&conta=<id>` (título "Saldo inicial" na tela);
  - `shows the opening balance with a link`: a conta `nubank` mostra "R$ 2.000,00 em 01/12/2026" e o link "Ver saldo inicial" para `/movimentacoes/t0`;
  - `offers to inform the opening balance`: `bancoAntigo` reativada, sem saldo inicial, mostra "Não informado." e o link "Informar saldo inicial";
  - remover os testes do campo de saldo e da data do saldo.

  Em `TransactionFormPage.test.tsx`, o aviso da data usa `openingBalance.date`.
- [ ] **Step 2:** `npx vitest run src/modules/accounts src/modules/transactions`. Expected: FAIL.
- [ ] **Step 3: Implementar** os tipos, as fixtures, o `AccountFormPage` sem os campos de saldo e com o bloco "Saldo inicial", e `startsLater` lendo `account.openingBalance?.date`. Depois de criar a conta, `navigate` para a rota do saldo inicial (a tela de destino chega na Task 4; o teste aqui só confere o caminho, pela URL).
- [ ] **Step 4:** `npm test && npm run lint && npx tsc -b`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): conta sem saldo inicial no cadastro`.

### Task 4: Frontend — formulário e linha do saldo inicial

**Files:**
- Modify: `modules/transactions/transactionTypes.ts`, `TransactionFormPage.tsx`, `TransactionsPage.tsx`, `transactionFixtures.ts`
- Test: `TransactionFormPage.test.tsx`, `TransactionsPage.test.tsx`

**Interfaces:**
- Consumes: `Account.openingBalance`, fixtures da Task 3.
- Produces:
  - `TRANSACTION_TYPE_LABELS.OPENING_BALANCE = 'Saldo inicial'`;
  - `FILTER_TYPES = [...TRANSACTION_TYPES, 'OPENING_BALANCE']`;
  - `transactionTypeFromQuery` aceita `OPENING_BALANCE`;
  - fixture `saldoInicialNubank` (`t0`, `2000.00`, `2026-12-01`, conta `a1`).

- [ ] **Step 1: Testes (falham).** Em `TransactionFormPage.test.tsx`:
  - `cria o saldo inicial negativo e volta para as contas`: conta `bancoAntigo` ativa e sem saldo inicial; "Valor" `150,50`, "Saldo negativo" marcado, "Saldo em" mantido. O POST leva `type` `OPENING_BALANCE`, `accountId`, `amount` `-150.50`, `categoryId` nulo e `paymentMethod` nulo. Depois navega para `/contas`.
  - `aceita saldo inicial zero`: `0,00` é aceito e enviado como `0.00`.
  - `conta que já tem saldo inicial mostra o link para ele`: `?conta=a1` mostra "Esta conta já tem saldo inicial." e o link "Ver saldo inicial" para `/movimentacoes/t0`, sem campo "Valor".
  - `edita o saldo inicial sem tipo nem conta`: `/movimentacoes/t0` não tem os radios de tipo, a categoria nem o meio de pagamento. O PUT leva o novo valor, e depois volta para a lista do mês.
  - `"Agora não" volta para as contas`.

  Em `TransactionsPage.test.tsx`:
  - `mostra o saldo inicial numa linha neutra`: a linha "Saldo inicial" mostra `R$ 2.000,00` sem "+" e a conta. A carteira negativa mostra `-R$ 150,50`.
  - `filtra por saldo inicial`: escolher "Saldo inicial" em "Tipo" pede `type=OPENING_BALANCE`.
- [ ] **Step 2:** `npx vitest run src/modules/transactions`. Expected: FAIL.
- [ ] **Step 3: Implementar.**
  - **`TransactionFormPage`:** com `initial?.type === 'OPENING_BALANCE'` ou `?tipo=OPENING_BALANCE`, renderizar `OpeningBalanceForm`.
    - Conta: a do saldo inicial ou a de `?conta=`; inexistente ou arquivada na criação → aviso e link.
    - Campos: valor, "Saldo negativo", "Saldo em" (com `max` = hoje e a dica), observações.
    - Somente leitura nas mesmas condições do formulário comum. `CancelSection` reaproveitada.
    - Criar → `/contas`. Editar → lista do mês.
  - **`TransactionsPage`:** a linha do saldo inicial usa o ícone `Flag` (lucide), "Saldo inicial · data · conta", e o valor neutro formatado com o sinal do próprio número. O filtro "Tipo" usa `FILTER_TYPES`.
- [ ] **Step 4:** `npm test && npm run lint && npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): formulário e linha do saldo inicial`.

### Final

- Revisão do branch inteiro (revisor novo, modelo mais capaz) e uma passada de correções, cada uma com RED→GREEN.
- **Fumaça no banco de desenvolvimento**, nesta ordem:
  1. antes de subir o backend novo, guardar por SQL o saldo de cada conta pela fórmula antiga;
  2. subir o backend (aplica V8 e V9);
  3. comparar com o saldo de `GET /api/v1/accounts` de cada espaço, ou pela fórmula nova em SQL.
  4. Conferir também o fluxo criar conta → saldo inicial → lista.
- Atualizar a descrição do PR #4 e o docs/§12 com as decisões tomadas na execução.
