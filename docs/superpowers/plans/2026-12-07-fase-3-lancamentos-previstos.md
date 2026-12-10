# Fase 3 — Lançamentos previstos — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A pagar e a receber: cadastro, edição e cancelamento de lançamentos previstos, quitação (parcial, com juros e desconto, de vários lançamentos), cancelamento da quitação, atraso calculado, a sugestão da RN-19 e as quitações na lista de movimentações.

**Architecture:**
- **Módulo `schedule`** (docs/architecture.md §5): dono de `scheduled_entries` e `payment_allocations`.
- **Criação da quitação:** o `schedule` chama `TransactionService.createSettlement` (transaction.application) para criar a movimentação, grava as alocações e recalcula a situação dos lançamentos.
- **O que `transaction` precisa saber das quitações:** declara a interface `Settlements` (alocações de cada movimentação, aviso de quitação cancelada, partes por categoria), implementada pelo `schedule`. É a mesma inversão de `AccountMovements` e `CategoryUsage` na fase 2, sem ciclo entre módulos nem entre beans.
- **Situação dos lançamentos:** a gravada é recalculada pelo `schedule`, que pergunta ao `transaction` quais movimentações estão `POSTED` (`TransactionQueries.postedAmong`). "Atrasado" é calculado na leitura.

**Tech Stack:** Java 21, Spring Boot 4.2, Hibernate 7, Flyway, PostgreSQL 18 (RLS forçado), React 19 + Vite + TypeScript, Vitest + RTL.

**Spec:** `docs/architecture.md` §10.4 e §12 itens 54–63; `docs/business-rules.md` RN-01, RN-02, RN-06, RN-09 a RN-19, RN-62, RN-70; `docs/database.md` §3.4 (`scheduled_entries`, `payment_allocations`), §5 e §6.

## Global Constraints

- **Migração V10:**
  - `scheduled_entries` sem `recurrence_rule_id`, `recurrence_date`, `installment_id` e `invoice_id`;
  - `source_type` só `MANUAL`;
  - FKs compostas;
  - CHECKs: `amount > 0`, `status IN ('PENDING','PARTIALLY_PAID','PAID','CANCELED')`, `direction IN ('OUT','IN')`, `(status = 'CANCELED') = (canceled_at IS NOT NULL)`, `status <> 'CANCELED' OR cancel_reason IS NOT NULL`;
  - índices de `database.md`, menos o da recorrência;
  - RLS forçado nas duas tabelas;
  - `payment_allocations`: `REVOKE UPDATE` do papel da aplicação; `amount > 0`, `interest_amount >= 0`, `discount_amount >= 0` e `discount_amount < amount`; UQ `(transaction_id, scheduled_entry_id)`;
  - nenhuma das duas recebe `GRANT DELETE`.
- **Auditoria:**
  - entidade `SCHEDULED_ENTRY`, com as ações `CREATE`, `UPDATE` e `CANCEL`;
  - a quitação é o `CREATE` da movimentação, com `allocations` nos valores de depois;
  - a mudança de situação (derivada) não é auditada.
- **Quitação:** `OUT` → `EXPENSE` e `IN` → `INCOME`, sem categoria, com valor Σ (amount + interest − discount). As travas vêm nesta ordem: lançamentos (`FOR UPDATE`, por id), depois a conta (`FOR SHARE`).
- **Situação efetiva:** `OVERDUE` quando a gravada é `PENDING` ou `PARTIALLY_PAID` e `due_date` < hoje no fuso do tenant. `remainingAmount` = `amount − paidAmount`, e zero quando `CANCELED`.
- **Ordem da lista:** `OPEN` e `OVERDUE` por `due_date` asc e `id` asc; `PAID` e `CANCELED` por `due_date` desc e `id` desc.
- **Mensagens da API** (títulos e detalhes nos 404 e 409; textos por campo nos 400):
  - 404: "Lançamento não encontrado" / "O lançamento não existe."
  - 409 quitado: "Lançamento quitado" / "Um lançamento quitado não pode ser alterado. Cancele a quitação antes."
  - 409 cancelado: "Lançamento cancelado" / "Um lançamento cancelado não pode ser alterado."
  - Campos do lançamento:
    - `direction`: "Escolha se é a pagar ou a receber."; na edição, "A direção não muda.";
    - `description`: "Informe a descrição.";
    - `amount`: "Informe o valor.", "O valor deve ser maior que zero." e, na edição, "O valor não pode ficar abaixo do já quitado.";
    - `dueDate`: "Informe o vencimento.";
    - `categoryId`: "Escolha a categoria.", "Categoria não encontrada.", "Esta categoria está arquivada.", "Escolha uma categoria de despesa." (OUT) e "Escolha uma categoria de receita." (IN);
    - `accountId`: "Conta não encontrada." e "Esta conta está arquivada.";
    - tamanhos: "Use no máximo 255 caracteres." e "Use no máximo 1000 caracteres.".
  - Cancelamento: `reason` "Informe o motivo.".
  - Campos da quitação:
    - `allocations`: "Escolha ao menos um lançamento.";
    - `allocations[i].scheduledEntryId`: "Lançamento não encontrado.", "Este lançamento não está em aberto.", "Lançamento repetido." e "Os lançamentos precisam ser da mesma direção.";
    - `allocations[i].amount`: "Informe o valor.", "O valor deve ser maior que zero." e "O valor passa do que falta quitar.";
    - `allocations[i].interestAmount`: "Os juros não podem ser negativos.";
    - `allocations[i].discountAmount`: "O desconto não pode ser negativo." e "O desconto deve ser menor que o valor quitado.";
    - `accountId`, `date` e `description`: os mesmos textos das movimentações.
  - Edição de uma quitação (RN-09):
    - `type`: "O tipo da quitação não muda.";
    - `accountId`: "A conta da quitação não muda.";
    - `amount`: "O valor da quitação não muda. Cancele e registre de novo.";
    - `categoryId`: "A quitação não tem categoria.".
- **Textos da tela:**
  - **Navegação e lista:**
    - menu "A pagar e receber"; abas "A pagar" e "A receber";
    - situação: "Em aberto", "Atrasados", "Quitados" e "Cancelados";
    - etiquetas "Pendente", "Parcial", "Atrasado", "Pago" ou "Recebido", e "Cancelado";
    - totais "Em aberto" e "Atrasado";
    - botões "Novo a pagar", "Novo a receber", "Pagar selecionados" e "Receber selecionados";
    - lista vazia: "Nada por aqui.".
  - **Formulário do lançamento:**
    - direção "A pagar" e "A receber";
    - campos "Descrição", "Valor", "Vencimento", "Categoria", "Conta prevista" (opção "Nenhuma"), "Emissão" e "Observações";
    - títulos "Novo a pagar", "Novo a receber", "Editar a pagar", "Editar a receber", "Lançamento quitado" e "Lançamento cancelado".
  - **Detalhe do lançamento:**
    - seção "Quitações", com "Quitado" e "Falta";
    - botões "Registrar pagamento" ou "Registrar recebimento", e "Cancelar lançamento" ("Motivo do cancelamento", "Confirmar cancelamento").
  - **Tela de quitação:**
    - título "Registrar pagamento" ou "Registrar recebimento";
    - campos "Conta", "Data", "Meio de pagamento" ("Não informado"), "Descrição" e "Observações";
    - por lançamento: "Valor a quitar" e o botão "Juros ou desconto", que abre "Juros" e "Desconto";
    - linha "Total";
    - descrição padrão com vários lançamentos: "Pagamento de N lançamentos" ou "Recebimento de N lançamentos".
  - **Movimentações:**
    - RN-19 com uma sugestão: "É o pagamento de 'Aluguel' (vence 05/12)?" ou "É o recebimento de …", com os botões "Sim, quitar" e "Não";
    - RN-19 com várias: "É o pagamento de um destes?" ("É o recebimento de um destes?"), com um botão por lançamento ("Aluguel (vence 05/12)") e o botão "Não";
    - quitação com vários lançamentos: "N lançamentos"; no formulário dela, a seção "Quitação de".
- **Rotas:** `/previstos` (`?direcao=IN`, `?situacao=atrasados|quitados|cancelados`), `/previstos/novo?direcao=OUT|IN`, `/previstos/:id` e `/previstos/quitar?ids=a,b`.
- Commits em pt-BR, um por passo lógico, com push. Nada no `main`.

## Review Focus

1. **Duas quitações ao mesmo tempo no mesmo lançamento:** a soma nunca passa do valor. A segunda espera a trava e é recusada com 400 no `amount`. → `concurrentSettlementsNeverExceedTheAmount` (Task 3)
2. **Valor do lançamento editado para exatamente o já quitado** → vira quitado; abaixo → 400. → `amountDownToPaidMarksPaid` (Task 4)
3. **Atraso na virada do dia no fuso do espaço:** vence hoje não é atrasado; vencia ontem, é. → `overdueUsesTheSpaceToday` (Task 2)
4. **Cancelar uma quitação de vários lançamentos** reabre todos, cada um com a situação certa. → `cancelingASettlementReopensEveryEntry` (Task 4)
5. **Filtro de categoria com uma quitação de duas categorias:** a linha aparece, e o total conta só a parte da categoria filtrada. → `categoryFilterCountsOnlyThatCategoryPart` (Task 5)

---

### Task 1: Banco e domínio (V10)

**Files:**
- Create:
  - `backend/src/main/resources/db/migration/V10__lancamentos_previstos.sql`;
  - em `backend/src/main/java/tech/brunobrito/gestorpessoal/schedule/domain/`: `EntryDirection.java` (`OUT`, `IN`), `EntryStatus.java` (`PENDING`, `PARTIALLY_PAID`, `PAID`, `CANCELED`), `EntrySourceType.java` (`MANUAL`), `ScheduledEntry.java` e `PaymentAllocation.java`;
  - `schedule/infrastructure/ScheduledEntryRepository.java` e `PaymentAllocationRepository.java`.
- Test: `backend/src/test/java/tech/brunobrito/gestorpessoal/schedule/ScheduleTablesTest.java`

**Interfaces:**
- Produces:
  - `ScheduledEntry.create(UUID tenantId, UUID createdBy, EntryDirection, String description, BigDecimal amount, LocalDate dueDate, LocalDate issueDate, UUID categoryId, UUID accountId, String notes)`;
  - `update(String, BigDecimal, LocalDate, LocalDate, UUID, UUID, String)`;
  - `applyPaid(BigDecimal paid)`: recalcula `PENDING`, `PARTIALLY_PAID` ou `PAID`, e não mexe em `CANCELED`;
  - `cancel(Instant at, String reason)`, `isOpen()` e os getters;
  - `PaymentAllocation.create(UUID tenantId, UUID transactionId, UUID scheduledEntryId, BigDecimal amount, BigDecimal interest, BigDecimal discount)`, `cash()` (amount + interest − discount);
  - `ScheduledEntryRepository` (`JpaSpecificationExecutor`): `findByIdForUpdate(UUID)` e `findAllByIdInForUpdate(Collection<UUID>)` (`PESSIMISTIC_WRITE`, `order by id`);
  - `PaymentAllocationRepository`: `findByScheduledEntryIdIn(Collection<UUID>)`, `findByTransactionIdIn(Collection<UUID>)` e `existsByScheduledEntryCategory…` (consulta por categoria, usada na Task 5).

- [ ] **Step 1: Testes da tabela (falham).** `ScheduleTablesTest`, no estilo de `TransactionsTableTest`, com inserts por SQL no contexto do tenant:
  - `amountMustBePositive`;
  - `canceledNeedsDateAndReason`;
  - `allocationDiscountMustBeBelowAmount` (desconto igual ao valor → 23514);
  - `allocationIsUniquePerTransactionAndEntry` (23505);
  - `appCannotUpdateNorDeleteAllocations` (42501, como `appRoleCannotUpdateOrDeleteAuditLogs`);
  - `appCannotDeleteScheduledEntries` (42501);
  - `entryOfAnotherTenantAccountIsRejected` (FK composta, 23503);
  - `tenantSeesOnlyItsOwnEntries`.

  O `RlsCoverageTest` já pega as tabelas novas.
- [ ] **Step 2:** `./mvnw -q test -Dtest=ScheduleTablesTest`. Expected: FAIL (relação não existe).
- [ ] **Step 3: Implementar** a V10, as entidades e os repositórios (o mapeamento JPA segue `FinancialTransaction`).
- [ ] **Step 4:** `./mvnw -q test -Dtest='ScheduleTablesTest,RlsCoverageTest'`. Expected: PASS.
- [ ] **Step 5: Commit** `feat: tabelas de lançamentos previstos e alocações`.

### Task 2: API dos lançamentos previstos

**Files:**
- Create:
  - `schedule/application/`: `ScheduleService.java`, `EntryBalances.java`, `EntryCommand.java`, `EntryFilter.java`, `EntrySituation.java` (`OPEN`, `OVERDUE`, `PAID`, `CANCELED`), `EntryResponse.java`, `EntryPage.java` (`items`, `page`, `size`, `totalItems`, `totalPages` e `totals {open, overdue}`), `ScheduleException.java`, `ScheduleQueries.java` (implementa `CategoryUsage`);
  - `schedule/api/`: `ScheduledEntryController.java`, `EntryRequest.java`, `CancelEntryRequest.java`.
- **Beans sem ciclo:** `EntryBalances` depende só dos repositórios do `schedule` e de `TransactionQueries`. `ScheduleQueries` usa `EntryBalances`, nunca `ScheduleService`. `CategoryService` recebe `ScheduleQueries` como `CategoryUsage`, e `ScheduleService` depende de `CategoryService`.
- Modify:
  - `transaction/application/TransactionQueries.java` (`postedAmong`);
  - `category/application/CategoryService.java` (`List<CategoryUsage>`);
  - `ModuleBoundariesTest` (módulo `schedule`).
- Test: `schedule/ScheduledEntryApiTest.java`, `category/CategoryApiTest.java`, `account/AccountApiTest.java`

**Interfaces:**
- Consumes: Task 1.
- Produces:
  - `TransactionQueries.postedAmong(Collection<UUID> transactionIds)` → `Set<UUID>`;
  - `ScheduleService.listEntries(EntryFilter, int page, int size)` → `EntryPage` (filtro: `direction`, `situation`, `from`, `to`, `categoryId`, `accountId`);
  - `getEntry(UUID)`, `createEntry(UUID userId, EntryCommand)`, `updateEntry(UUID, EntryCommand)` e `cancelEntry(UUID, String reason)`;
  - `EntryBalances.paidAmounts(Collection<UUID> entryIds)` → `Map<UUID, BigDecimal>`, com o pago = Σ das alocações de movimentações `POSTED`;
  - `EntryBalances.recalculate(Collection<ScheduledEntry> lockedEntries)`, com os lançamentos já travados por quem chama;
  - `EntryResponse(UUID id, EntryDirection direction, String status, String description, String amount, String paidAmount, String remainingAmount, LocalDate issueDate, LocalDate dueDate, UUID categoryId, UUID accountId, String notes, Instant canceledAt, String cancelReason, List<EntrySettlement> settlements)`, com `settlements` nulo na lista.

- [ ] **Step 1: Testes (falham).** `ScheduledEntryApiTest`:
  - `createsPayableWithFields`: 201, `status` `PENDING`, `paidAmount` `0.00`, `remainingAmount` igual ao valor, auditoria `CREATE`.
  - `rejectsInvalidFieldsTogether`: sem descrição, valor 0, sem vencimento e categoria de receita num `OUT` → quatro erros de campo com os textos das Global Constraints.
  - `rejectsArchivedOrForeignCategoryAndAccount`.
  - `pastDueDateIsAccepted`, e o lançamento sai como `OVERDUE`.
  - `overdueUsesTheSpaceToday` (`MutableClock`): vence hoje → `PENDING`; mudar o relógio para o dia seguinte → `OVERDUE`.
  - `listsBySituationWithOrderAndTotals`: abertos por vencimento asc; `OVERDUE` só os vencidos; `PAID`/`CANCELED` desc; `totals.open` e `totals.overdue`; outro tenant não aparece.
  - `updateChangesFieldsButNotDirection`: 200, e `direction` diferente → 400 "A direção não muda."; auditoria `UPDATE` com antes e depois.
  - `cancelNeedsReasonAndClosesTheEntry`: `{}` → 400; com motivo → `CANCELED`, `remainingAmount` `0.00`, auditoria `CANCEL`; editar ou cancelar de novo → 409 "Lançamento cancelado".
  - `otherTenantsEntryIsNotFound`: 404 em `GET`, `PUT` e `cancel`.

  Em `CategoryApiTest`: `typeCannotChangeOnceUsedByAnEntry` (409, como o de movimentações) e `categoryUsedByAnEntryCannotBeDeleted`. Em `AccountApiTest`: `accountUsedByAnEntryCannotBeDeleted`.
- [ ] **Step 2:** `./mvnw -q test -Dtest='ScheduledEntryApiTest,CategoryApiTest,AccountApiTest'`. Expected: FAIL (404 nas rotas novas).
- [ ] **Step 3: Implementar.**
  - **Escrita:** criar e editar travam a categoria (`CategoryService.findForMovement`) e a conta (`AccountService.lockForMovement`), e validam tudo junto num 400. Editar e cancelar usam `findByIdForUpdate`.
  - **Leitura:** a situação efetiva e os valores vêm de `paidAmounts`. A lista é por `Specification` na situação gravada (mais `due_date` < hoje para `OVERDUE`); os totais somam o restante dos abertos da direção (com os mesmos filtros, menos a situação).
  - **Categorias:** `CategoryService` passa a receber `List<CategoryUsage>`, e "em uso" vale se qualquer uma disser que sim.
- [ ] **Step 4:** `./mvnw -q test -Dtest='ScheduledEntryApiTest,CategoryApiTest,AccountApiTest,ModuleBoundariesTest'`. Expected: PASS.
- [ ] **Step 5: Commit** `feat: API de lançamentos previstos`.

### Task 3: Registrar quitação

**Files:**
- Create:
  - `transaction/application/Settlements.java` (interface), `SettlementAllocation.java`, `SettlementTransaction.java`;
  - `schedule/application/SettlementService.java`, `SettlementCommand.java`;
  - `schedule/api/SettlementController.java`, `SettlementRequest.java`.
- Modify:
  - `transaction/application/TransactionService.java` (`createSettlement`; a resposta com `allocations`);
  - `TransactionResponse.java` (`allocations`);
  - `TransactionQueries.java` (`summaries`);
  - `schedule/application/ScheduleQueries.java` (implementa `Settlements`);
  - `ScheduleService.getEntry` (`settlements`).
- Test: `schedule/SettlementApiTest.java`

**Interfaces:**
- Consumes: Tasks 1 e 2.
- Produces:
  - `Settlements.allocationsOf(Collection<UUID> transactionIds)` → `Map<UUID, List<SettlementAllocation>>`, com `SettlementAllocation(UUID scheduledEntryId, String entryDescription, UUID entryCategoryId, BigDecimal amount, BigDecimal interestAmount, BigDecimal discountAmount)`;
  - `TransactionService.createSettlement(UUID userId, SettlementTransaction)` → `UUID` (propagação `MANDATORY`); `SettlementTransaction(TransactionType type, UUID accountId, BigDecimal amount, LocalDate date, String description, PaymentMethod paymentMethod, String notes, List<Map<String, Object>> allocations)`;
  - `TransactionQueries.summaries(Collection<UUID>)` → `Map<UUID, TransactionSummary(UUID id, LocalDate date, UUID accountId, TransactionStatus status)>`;
  - `TransactionResponse` ganha `List<AllocationResponse> allocations`, com `AllocationResponse(UUID scheduledEntryId, String description, UUID categoryId, String amount, String interestAmount, String discountAmount)`;
  - `SettlementService.settle(UUID userId, SettlementCommand)` → `TransactionResponse`.

- [ ] **Step 1: Testes (falham).** `SettlementApiTest`:
  - `settlesOneEntryFully`:
    - 201 com `type` `EXPENSE`, `categoryId` nulo e `allocations[0]`;
    - lançamento `PAID`, `remainingAmount` `0.00`;
    - saldo da conta diminuiu;
    - a auditoria `CREATE` da movimentação traz `allocations`.
  - `partialThenRest`: quitação parcial → `PARTIALLY_PAID`; o resto → `PAID`.
  - `interestAndDiscount`: valor 100, juros 5 e desconto 2 → movimentação de `103.00`; desconto igual ao valor → 400.
  - `settlesSeveralEntriesOfTheSameDirection`: a pagar com a pagar → uma movimentação somando os dois. A pagar com a receber → 400 "Os lançamentos precisam ser da mesma direção.".
  - `incomeSettlementIsAnIncome`: `IN` → `INCOME`.
  - `rejectsOverpaymentRepeatedAndClosedEntries`: passar do que falta, lançamento repetido, lançamento quitado e lançamento cancelado → 400 em `allocations[i]…`.
  - `rejectsArchivedAccountAndFutureDate`.
  - `concurrentSettlementsNeverExceedTheAmount`: `whileRowIsHeld` segura o lançamento com `select … for update` (`update scheduled_entries set notes = notes where id = ?`). A requisição concorrente espera e, depois que a outra transação grava uma alocação do valor cheio, recebe 400 em `allocations[0].amount`.
  - `entryDetailListsItsSettlements`: `GET /scheduled-entries/{id}` traz `settlements` com data, conta, valores e `status`.
  - `regularIncomeStillNeedsCategory`: `POST /transactions` `INCOME` sem categoria → 400 (RN-06 continua para movimentação comum).
- [ ] **Step 2:** `./mvnw -q test -Dtest=SettlementApiTest`. Expected: FAIL.
- [ ] **Step 3: Implementar.**
  - **`SettlementService`:**
    1. trava os lançamentos (`findAllByIdInForUpdate`);
    2. valida (todos os erros juntos);
    3. chama `createSettlement`;
    4. grava as alocações;
    5. chama `recalculate`.
  - **`createSettlement`:**
    - trava a conta (`FOR SHARE`) e valida conta e data como em `validate`;
    - grava sem categoria e audita `CREATE` com `allocations`;
    - usa `saveNow`, para que o flush deixe a movimentação visível a `postedAmong`.
  - **`TransactionResponse.from`** recebe as alocações. A lista e o `GET` pedem `allocationsOf` em lote.
- [ ] **Step 4:** `./mvnw -q test -Dtest='SettlementApiTest,TransactionApiTest,TransactionListTest,ModuleBoundariesTest'`. Expected: PASS.
- [ ] **Step 5: Commit** `feat: quitação de lançamentos previstos`.

### Task 4: Cancelar e editar a quitação; valor do lançamento

**Files:**
- Modify:
  - `transaction/application/TransactionService.java` (cancelar: flush e depois `settlements.settlementCanceled`; editar uma quitação com as regras da RN-09);
  - `Settlements.java` (`settlementCanceled`);
  - `schedule/application/ScheduleQueries.java`;
  - `ScheduleService.updateEntry` (valor contra o já quitado).
- Test: `schedule/SettlementChangeTest.java`

**Interfaces:**
- Produces: `Settlements.settlementCanceled(UUID transactionId)`. Trava os lançamentos da quitação (`FOR UPDATE`, por id) e chama `EntryBalances.recalculate`; roda na transação do cancelamento.

- [ ] **Step 1: Testes (falham).** `SettlementChangeTest`:
  - `cancelingASettlementReopensEveryEntry`: uma quitação de dois lançamentos (um cheio, um parcial). Cancelar → os dois voltam para `PENDING`, e o saldo da conta volta.
  - `cancelingOneOfTwoSettlementsKeepsTheOther`: duas quitações parciais; cancelar uma → `PARTIALLY_PAID` com o pago da outra.
  - `settlementEditsOnlyDescriptionDateMethodAndNotes`:
    - PUT com nova descrição, data de ontem e meio Pix → 200;
    - PUT mudando o valor, a conta, o tipo ou com categoria → 400 nos campos, com os textos das Global Constraints.
  - `amountDownToPaidMarksPaid`: lançamento de 100 com 60 quitado. PUT com 60 → `PAID`; com 50 → 400 "O valor não pode ficar abaixo do já quitado."; depois de quitado, PUT → 409.
  - `paidEntryCannotBeCanceledUntilTheSettlementIs`: cancelar quitado → 409; cancelar a quitação → o lançamento volta a aberto e pode ser cancelado.
- [ ] **Step 2:** `./mvnw -q test -Dtest=SettlementChangeTest`. Expected: FAIL.
- [ ] **Step 3: Implementar** conforme as Interfaces.
- [ ] **Step 4:** `./mvnw -q test -Dtest='SettlementChangeTest,SettlementApiTest,TransactionChangeTest'`. Expected: PASS.
- [ ] **Step 5: Commit** `feat: cancelar e editar quitação`.

### Task 5: Lista de movimentações com quitações (RN-17) e sugestão (RN-19)

**Files:**
- Modify:
  - `transaction/application/TransactionService.listTransactions`;
  - `transaction/infrastructure/TransactionSpecifications.java` (parâmetro `Set<UUID> settlementsOfCategory`);
  - `Settlements.java` (`settlingCategory`, `categoryCash`);
  - `schedule/application/ScheduleQueries.java`;
  - `ScheduleService.matches`;
  - `ScheduledEntryController` (`GET /matches`).
- Test: `schedule/SettlementListTest.java`

**Interfaces:**
- Produces:
  - `Settlements.settlingCategory(UUID categoryId)` → `Set<UUID>`: as quitações com alguma alocação num lançamento dessa categoria;
  - `Settlements.categoryCash(Collection<UUID> transactionIds, UUID categoryId)` → `Map<UUID, BigDecimal>`: Σ `cash()` das alocações dessa categoria;
  - `ScheduleService.matches(EntryDirection, BigDecimal amount, LocalDate date)` → `List<EntryResponse>`: abertos dessa direção com o restante igual ao valor e o vencimento entre data − 7 e data + 7.

- [ ] **Step 1: Testes (falham).** `SettlementListTest`:
  - `listShowsSettlementWithItsAllocations`: a lista traz `allocations` em cada item.
  - `categoryFilterCountsOnlyThatCategoryPart`:
    - uma quitação de dois lançamentos: Moradia 100 e Alimentação 30;
    - filtro Moradia → a quitação aparece e `totals.expense` = `100.00`;
    - sem filtro → `130.00`.
  - `matchesFindOpenEntriesWithTheSameRemainingWithinSevenDays`:
    - aparecem: valor igual, vence em data + 7;
    - não aparecem: data + 8, outro valor, outra direção, quitado;
    - um parcial aparece pelo restante.
- [ ] **Step 2:** `./mvnw -q test -Dtest=SettlementListTest`. Expected: FAIL.
- [ ] **Step 3: Implementar.**
  - **Filtro de categoria:**
    - especificação com `category_id = X OR id IN settlementsOfCategory`;
    - totais: Criteria das movimentações comuns da categoria, mais `categoryCash` das quitações que passaram nos outros filtros (não canceladas), somado por tipo.
  - **`matches`:** abertos da direção com vencimento no intervalo, filtrados em Java pelo restante.
- [ ] **Step 4:** `./mvnw -q verify > $WS/verify-t5.log`. Expected: BUILD SUCCESS.
- [ ] **Step 5: Commit** `feat: quitações na lista de movimentações e sugestão de quitação`.

### Task 6: Frontend — tipos, API e a lista `/previstos`

**Files:**
- Create:
  - `frontend/src/services/scheduleApi.ts`;
  - `frontend/src/modules/schedule/`: `ScheduledEntriesPage.tsx`, `Schedule.module.css`, `scheduleLabels.ts`, `scheduleFixtures.ts`, `ScheduledEntriesPage.test.tsx`.
- Modify: `services/types.ts`, `App.tsx` (rotas), `layouts/AppLayout.tsx` (menu).

**Interfaces:**
- Produces:
  - tipos: `EntryDirection`, `EntryStatus` (com `OVERDUE`), `EntrySituation`, `ScheduledEntry`, `EntrySettlement`, `EntryInput`, `EntryPage`, `SettlementInput`, `Allocation`;
  - `Transaction.allocations: Allocation[]`;
  - `scheduleApi`: `listEntries(filters)`, `getEntry(id)`, `createEntry`, `updateEntry`, `cancelEntry(id, reason)`, `matches(direction, amount, date)`, `settle(input)`;
  - `statusLabel(status, direction)`.

- [ ] **Step 1: Testes (falham).** `ScheduledEntriesPage.test.tsx`:
  - `mostra os abertos a pagar com etiquetas e totais`: as etiquetas Pendente, Parcial, Atrasado e os totais "Em aberto" e "Atrasado".
  - `troca para a receber pela aba e pela URL`: pede `direction=IN`.
  - `filtra quitados e mostra "Recebido" na aba a receber`.
  - `seleciona dois e vai para a quitação`: o link "Pagar selecionados" aponta para `/previstos/quitar?ids=e1,e2`.
  - `lista vazia`: "Nada por aqui.".
- [ ] **Step 2:** `npx vitest run src/modules/schedule`. Expected: FAIL.
- [ ] **Step 3: Implementar** no padrão de `TransactionsPage`: `useTenantData`, a URL com `replace` e "Carregar mais".
- [ ] **Step 4:** `npm test && npx oxlint && npx tsc -b`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): lista de lançamentos previstos`.

### Task 7: Frontend — formulário e detalhe do lançamento

**Files:**
- Create: `modules/schedule/ScheduledEntryFormPage.tsx`, `ScheduledEntryFormPage.test.tsx`
- Modify: `App.tsx`

- [ ] **Step 1: Testes (falham):**
  - `cria um a pagar e volta para a lista`: corpo com `direction` `OUT`, valor `1500.00`, vencimento, categoria e `accountId` nulo.
  - `?direcao=IN mostra só categorias de receita`.
  - `edita sem mudar a direção`: os radios ficam desabilitados.
  - `mostra as quitações, o quitado e o que falta, com link para a movimentação`.
  - `cancela com motivo`.
  - `quitado fica só para leitura e sem cancelar`.
  - `"Registrar pagamento" leva à quitação deste lançamento`.
- [ ] **Step 2:** `npx vitest run src/modules/schedule`. Expected: FAIL.
- [ ] **Step 3: Implementar.** Reaproveita `FormField`, `SelectField`, `TextAreaField` e a validação de valor de `services/money`.
- [ ] **Step 4:** `npm test && npx oxlint && npx tsc -b`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): formulário do lançamento previsto`.

### Task 8: Frontend — tela de quitação

**Files:**
- Create: `modules/schedule/SettlementPage.tsx`, `SettlementPage.test.tsx`
- Modify: `App.tsx`

- [ ] **Step 1: Testes (falham):**
  - `quita um lançamento com o valor que falta e volta para a lista`:
    - conta padrão: a prevista;
    - descrição padrão: a do lançamento;
    - o corpo de `POST /settlements` leva a alocação certa.
  - `com juros e desconto o total muda`: valor 100, juros 5 e desconto 2 → "Total" `R$ 103,00`, e o corpo leva os três valores.
  - `quita dois de uma vez com a descrição "Pagamento de 2 lançamentos"`.
  - `mostra o erro do servidor embaixo do valor do lançamento`: 400 em `allocations[0].amount`.
  - `lançamento que não está em aberto não entra`: ids inválidos ou fechados mostram um aviso, sem o formulário.
- [ ] **Step 2:** `npx vitest run src/modules/schedule`. Expected: FAIL.
- [ ] **Step 3: Implementar.** O total é calculado em centavos (`sumMoney`).
- [ ] **Step 4:** `npm test && npx oxlint && npx tsc -b`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): registrar quitação`.

### Task 9: Frontend — quitações em Movimentações e a sugestão RN-19

**Files:**
- Modify: `modules/transactions/TransactionsPage.tsx`, `TransactionFormPage.tsx`, `transactionFixtures.ts`
- Test: `TransactionsPage.test.tsx`, `TransactionFormPage.test.tsx`

- [ ] **Step 1: Testes (falham).**
  - Em `TransactionsPage.test.tsx`:
    - `a quitação mostra a categoria do lançamento`;
    - `quitação de vários mostra "2 lançamentos"`.
  - Em `TransactionFormPage.test.tsx`:
    - `quitação: só descrição, data, meio e observações mudam, e mostra "Quitação de" com link`;
    - `sugere quitar o lançamento parecido e, com "Sim, quitar", envia uma quitação`: `GET /scheduled-entries/matches` → um item; o envio vai para `POST /settlements`, não para `/transactions`;
    - `"Não" segue como despesa comum`;
    - `com dois parecidos, a pessoa escolhe qual`.
- [ ] **Step 2:** `npx vitest run src/modules/transactions`. Expected: FAIL.
- [ ] **Step 3: Implementar.** A sugestão é pedida quando tipo, valor e data são válidos, só na criação de receita ou despesa.
- [ ] **Step 4:** `npm test && npx oxlint && npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): quitações em movimentações e sugestão de quitação`.

### Final

- Revisão do branch inteiro por um revisor novo, no modelo mais capaz, e uma passada de correções, cada uma com RED→GREEN.
- Fumaça HTTP no banco de desenvolvimento:
  - cadastrar a pagar e a receber;
  - quitar parcial com juros;
  - cancelar a quitação;
  - conferir a sugestão e o filtro de categoria;
  - conferir a auditoria no banco.
- PR `fase-3-lancamentos-previstos` → `fase-2-movimentacoes`, com as decisões e os achados menores.
