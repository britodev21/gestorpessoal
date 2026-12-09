# Fase 5 — Cartão de crédito básico — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cartões de crédito como contas, com compras à vista e parceladas distribuídas nas faturas, a fatura como lançamento a pagar que acompanha o total, e o pagamento da fatura como transferência.

**Architecture:**
- **Módulo novo `card`** (`domain`, `infrastructure`, `application`, `api`), dono de `credit_cards`, `invoices` e `invoice_items`. Os outros módulos continuam donos do que já tinham:
  - a conta do cartão é criada e renomeada pelo `account`;
  - o plano de parcelas e o lançamento da fatura são gravados pelo `schedule`;
  - a compra é uma movimentação do `transaction`.
- **Sem ciclo entre beans:** cada interface é declarada por quem a usa e implementada no `card`, por classes que só dependem do que está listado.

  | Interface | Declarada em | Implementada por | Depende só de |
  |---|---|---|---|
  | `CardPurchases` | `transaction.application` | `CardPurchaseBook` | repositórios do cartão e serviços do `schedule` e do `account` |
  | `CardInvoices` | `schedule.application` | `CardInvoiceDirectory` | repositórios do cartão |

- **Cálculo puro no domínio:** `InvoiceCalendar` (datas da RN-92) e `InvoiceStatus.of` (RN-99), testados sem Spring. O frontend repete o calendário para a dica da compra.
- **Travas:** a compra e o cancelamento travam a linha do cartão (`FOR UPDATE`), depois as faturas (por id) e depois o lançamento da fatura. A quitação trava o lançamento e depois as contas. Nenhum caminho trava o cartão depois do lançamento, então duas operações nunca esperam uma pela outra em ordem invertida.

**Tech Stack:** Java 21, Spring Boot 4.2, Hibernate 7, Flyway, PostgreSQL 18 (RLS forçado), React 19 + Vite + TypeScript, Vitest + RTL.

**Spec:**
- `docs/architecture.md` §10.6 e §12, itens 24–26, 40 e 72–82;
- `docs/business-rules.md` RN-90 a RN-99, mais RN-01, RN-08, RN-09, RN-11, RN-14, RN-15, RN-16, RN-32 e RN-70;
- `docs/database.md` §3.3, §3.4, §3.5 e §3.8.

## Global Constraints

- **Migração V12 (`V12__cartao_de_credito.sql`):**
  - `financial_accounts_type_check` passa a aceitar `CREDIT_CARD`.
  - `credit_cards`, como em `database.md` §3.8, **sem `is_active`**. A situação é a da conta (Ruling 1).
    - CHECKs: `brand IN ('VISA','MASTERCARD','ELO','AMEX','HIPERCARD','OTHER')`, `credit_limit >= 0`, `closing_day BETWEEN 1 AND 31`, `due_day BETWEEN 1 AND 31`.
    - UQ `(tenant_id, id)` e UQ `(financial_account_id)`.
  - `invoices`:
    - CHECKs: `EXTRACT(DAY FROM reference_month) = 1` e `total_amount >= 0`;
    - UQ `(tenant_id, id)` e UQ `(credit_card_id, reference_month)`.
  - `invoice_items`:
    - CHECK `amount > 0`;
    - UQ `(tenant_id, id)`, UQ `(installment_id)` e UQ parcial `(transaction_id) WHERE installment_id IS NULL`;
    - índice `(tenant_id, transaction_id)`;
    - `REVOKE UPDATE`.
  - Todas as FKs são compostas `(tenant_id, …)`.
  - RLS forçado nas três tabelas. Nenhuma recebe `DELETE`.
  - `installment_plans`:
    - ganha `transaction_id`, com FK composta para `transactions` e UQ;
    - `source_type IN ('MANUAL','CREDIT_CARD')`;
    - novo CHECK `(source_type = 'CREDIT_CARD') = (transaction_id IS NOT NULL)`.
  - `scheduled_entries`:
    - ganha `invoice_id`, com FK composta para `invoices` e UQ;
    - `source_type IN ('MANUAL','RECURRENCE','INSTALLMENT','INVOICE')`;
    - sai `scheduled_entries_category_check`, e entram `(source_type = 'INVOICE') = (invoice_id IS NOT NULL)` e `(source_type = 'INVOICE') = (category_id IS NULL)`;
    - `scheduled_entries_installment_direction_check` vira `source_type NOT IN ('INSTALLMENT','INVOICE') OR direction = 'OUT'`.
- **Datas (RN-92, RN-93):**
  - a fatura do mês M vence no `due_day` de M;
  - ela fecha no `closing_day` de M quando `closing_day < due_day`, senão no `closing_day` de M−1;
  - dia inexistente vira o último dia do mês;
  - a compra cai no primeiro mês M, entre o mês da compra e dois meses depois, cuja data de fechamento é **posterior** à data da compra. Para comparar, usa-se a data gravada da fatura de M, se ela já existe, ou a calculada com os dias atuais (decisão 80);
  - a parcela k cai em M + (k−1).
- **Parcelas (RN-95, RN-32, decisão 75):**
  - de 1 a 48 (padrão 1). Com 1, há um item só, sem plano;
  - com mais de uma, há um plano `CREDIT_CARD` (`transaction_id` é a compra; sem categoria e sem conta) e N `installments`. O vencimento de cada um é o da fatura em que ele cai, os centavos vão para a 1ª (`InstallmentSplit.fromTotal`) e há um item por parcela;
  - planos `CREDIT_CARD` não aparecem em `/installment-plans`: a lista os ignora e `GET` ou `cancel` dão 404 (Ruling 2).
- **Total e lançamento (RN-94):**
  - total = Σ itens da fatura cuja compra está `POSTED`, recalculado depois de gravar a mudança;
  - o lançamento é `INVOICE`, `OUT`, sem categoria e sem conta, com vencimento igual ao da fatura e valor igual ao total, e o status é recalculado (RN-11);
  - total zero (nada pago) cancela o lançamento com o motivo "Fatura sem lançamentos", mantendo o último valor (`amount > 0`); um item novo reabre;
  - a descrição é `"Fatura {nome do cartão} — {mês}/{ano}"`, com o mês por extenso e minúsculo ("Fatura Nubank — março/2027");
  - renomear o cartão renomeia os lançamentos das faturas dele (Ruling 3);
  - `created_by` do lançamento é quem fez a primeira compra da fatura.
- **Situação (RN-99, decisão 81), com o "hoje" do espaço:**
  - `OPEN` se hoje < fechamento;
  - `PAID` se o restante é zero;
  - `OVERDUE` se hoje > vencimento;
  - `PARTIALLY_PAID` se há algo pago;
  - senão, `CLOSED`.
- **Fatura atual:** o mês em que cairia uma compra feita hoje. Se ela ainda não existe, a resposta traz uma fatura vazia com `entryId: null`, total zero, sem itens e as datas calculadas.
- **Disponível:** limite + saldo da conta do cartão.
- **Movimentações:**
  - a compra é `EXPENSE` na conta do cartão, com `payment_method = CREDIT_CARD`, gravado pelo servidor;
  - `installmentCount` só é aceito em conta de cartão;
  - receita, transferência e saldo inicial não aceitam conta de cartão (decisão 79);
  - na edição da compra, só mudam descrição, categoria e observações (decisão 76);
  - uma movimentação que não é compra não passa para conta de cartão;
  - a quitação de fatura é `TRANSFER` da conta que paga para a conta do cartão, e nenhuma quitação aceita conta de cartão como conta que paga.
- **Quitação de fatura (decisão 78):** sozinha na quitação, sem juros e sem desconto.
- **Lançamentos previstos, recorrências e parcelamentos manuais** não aceitam conta de cartão como conta prevista (Ruling 4).
- **Contas:**
  - `POST /accounts` com `CREDIT_CARD` é recusado;
  - `PUT /accounts/{id}` não edita uma conta de cartão nem transforma uma conta em cartão;
  - o "Saldo total" de Contas e o do início excluem cartões (§12 item 26).
- **Respostas:**
  - **Cartão:** `id`, `accountId`, `name`, `brand`, `creditLimit`, `available`, `closingDay`, `dueDay`, `active` e `currentInvoice`. O `GET` de um acrescenta `invoices`, do mês mais novo ao mais antigo.
  - **Fatura:** `month` ("2027-03"), `closingDate`, `dueDate`, `totalAmount`, `paidAmount`, `remainingAmount`, `status` e `entryId`. A fatura de um mês acrescenta `items`.
  - **Item:** `transactionId`, `date`, `description`, `categoryId`, `installmentNumber`, `installmentCount`, `amount` e `canceled`.
  - **Movimentação:** acrescenta `installmentCount`, `creditCardId` e `invoices` (lista de "aaaa-mm"). Fora das compras, os dois primeiros são `null` e a lista é vazia (Ruling 5).
  - **Lançamento:** acrescenta `invoiceId` e `creditCardId`.
- **Auditoria:**
  - `CREDIT_CARD` `CREATE` e `UPDATE`, com `name`, `brand`, `creditLimit`, `closingDay` e `dueDay`;
  - o `CREATE` da compra leva `installmentCount` e `invoices`;
  - fatura, item, lançamento da fatura e plano do cartão não são auditados.
- **Mensagens da API:**
  - **Cartão:**
    - 404: "Cartão não encontrado" / "O cartão não existe.";
    - fatura inexistente ou mês inválido: 404 "Fatura não encontrada" / "Este cartão não tem fatura nesse mês.".
  - **Campos do cartão:**
    - `name`: "Informe o nome." e "Use no máximo 100 caracteres.";
    - nome repetido: 409 com `name` "Já existe uma conta com esse nome.";
    - `brand`: "Escolha a bandeira.";
    - `creditLimit`: "Informe o limite.", "O limite não pode ser negativo." e "Use até 13 dígitos e 2 casas decimais.";
    - `closingDay`: "Informe o dia de fechamento." e "Use um dia de 1 a 31.";
    - `dueDay`: "Informe o dia de vencimento." e "Use um dia de 1 a 31.".
  - **Contas:**
    - `POST /accounts` com cartão: `type` "Para cadastrar um cartão, use \"Novo cartão\".";
    - `PUT` de conta de cartão: 409 "Conta de cartão" / "Edite o cartão pela página dele.";
    - `PUT` para cartão: `type` "Uma conta não vira cartão.";
    - cartão arquivado na edição: o 409 de conta arquivada que já existe.
  - **Movimentações:**
    - receita: `accountId` "Receitas não usam conta de cartão.";
    - saldo inicial: `accountId` "Cartão não tem saldo inicial.";
    - transferência, no campo da conta de cartão: "Transferências não usam cartão. Para pagar a fatura, use \"Pagar fatura\".";
    - `installmentCount`: "Parcelas só em compras no cartão." e "Use de 1 a 48 parcelas.";
    - `amount`: "Cada parcela ficaria abaixo de R$ 0,01.";
    - `paymentMethod`: "Na compra no cartão, o meio de pagamento é o cartão.";
    - fatura paga: `date` "Esta compra cairia na fatura de março/2027, que já está paga.".
  - **Edição da compra:**
    - `type`: "O tipo da compra não muda.";
    - `accountId`: "A conta da compra não muda.";
    - `amount`: "O valor da compra não muda. Cancele e lance de novo.";
    - `date`: "A data da compra não muda. Cancele e lance de novo.";
    - `installmentCount`: "As parcelas não mudam. Cancele e lance de novo.";
    - outra movimentação para conta de cartão: `accountId` "Para lançar no cartão, registre uma nova despesa.".
  - **Cancelamento da compra:** 409 "Fatura já paga" / "Cancelar esta compra deixaria a fatura de março/2027 abaixo do que já foi pago nela.". O plano recebe o motivo "Compra cancelada: {motivo}", cortado em 255.
  - **Lançamentos e quitação:**
    - editar ou cancelar o lançamento da fatura: 409 "Lançamento de fatura" / "O lançamento da fatura acompanha as compras do cartão e não é editado nem cancelado à mão.";
    - quitação misturada: `allocations[i].scheduledEntryId` "A fatura é paga sozinha, sem outros lançamentos.";
    - juros: `allocations[i].interestAmount` "A fatura não tem juros aqui. Lance juros e multa como uma despesa.";
    - desconto: `allocations[i].discountAmount` "A fatura não tem desconto.";
    - conta que paga é cartão: `accountId` "Escolha uma conta que não seja cartão.";
    - conta prevista é cartão: `accountId` "Lançamentos previstos não usam conta de cartão.".
- **Textos da tela:**
  - **Contas:**
    - seção "Cartões de crédito", com o botão "Novo cartão";
    - linhas "Fatura atual {valor} · fecha dd/mm" e "Disponível {valor} de {limite}", mais uma barra de uso (`role="meter"`, nome "Limite usado");
    - vazio "Nenhum cartão ainda.";
    - "Arquivados (N)", com "Reativar".
  - **Bandeiras:** Visa, Mastercard, Elo, American Express, Hipercard e Outra.
  - **Formulário do cartão:**
    - títulos "Novo cartão" e "Editar cartão";
    - campos "Nome", "Bandeira", "Limite", "Dia de fechamento" e "Dia de vencimento";
    - dica "Fatura de janeiro: fecha 03/01, vence 10/01";
    - na edição, "Mudar os dias vale só para as faturas criadas depois.";
    - botão "Salvar".
  - **Página do cartão:**
    - "Limite usado {valor}" e "Disponível {valor} de {limite}";
    - destaque "Fatura de janeiro · Aberta", com o total, "Fecha 03/01 · vence 10/01", "Nova compra" e "Ver fatura" (só se a fatura existe);
    - "Faturas", com o mês, o total, a situação e o link "Pagar" quando há restante;
    - vazio "Nenhuma fatura ainda.";
    - "Editar cartão" e "Arquivar" (ou "Reativar").
  - **Situação da fatura:** "Aberta", "Fechada", "Parcial", "Paga" e "Atrasada".
  - **Fatura:**
    - título "Fatura de março/2027" e o nome do cartão;
    - "Fecha dd/mm · vence dd/mm";
    - "Total", "Pago" e "Restante";
    - item com "parcela 2 de 10"; o cancelado aparece riscado, com "Cancelada";
    - botão "Pagar fatura";
    - vazio "Nenhuma compra nesta fatura.".
  - **Nova despesa no cartão:**
    - opção da conta "Nubank (cartão)";
    - campo "Parcelas";
    - dica "Cai na fatura de março (vence 10/03)", ou, parcelada, "Cai nas faturas de março a dezembro: 10x de R$ 120,00". Com centavos, "R$ 120,05 na 1ª e 9x de R$ 120,00". O ano entra ("março/2028") quando não é o de hoje;
    - acima do disponível: "Passa do disponível no cartão ({valor}). A compra é registrada mesmo assim.";
    - o meio de pagamento some.
  - **Edição da compra:**
    - "Valor, data, conta e parcelas não mudam. Para corrigir, cancele e lance de novo.";
    - "Faturas:", com um link por mês.
  - **Lançamento da fatura:**
    - em "A pagar", o link vai para a fatura;
    - em `/previstos/:id`, aparece "Este lançamento é a fatura do cartão e acompanha as compras.", com "Ver fatura".
  - **Quitação:**
    - a fatura não tem "Juros ou desconto";
    - fatura junto de outros lançamentos: "A fatura é paga sozinha. Volte e escolha só ela.";
    - contas de cartão ficam fora da lista de contas.
- **Rotas:** `/cartoes/novo`, `/cartoes/:id`, `/cartoes/:id/editar` e `/cartoes/:id/faturas/:mes`. "Contas" fica marcado no menu nas rotas `/cartoes`.
- **Commits:** em pt-BR, um por passo lógico, com push. Nada no `main`.

## Rulings já tomados (custos se errado)

1. **`credit_cards` sem `is_active`:** arquivar é da conta (§10.6 "arquivar e reativar são os da conta"), e duas colunas com a mesma verdade divergiriam. `database.md` §3.8 é atualizado. Custo: uma coluna e uma sincronização, se algum dia o cartão precisar arquivar sem a conta.
2. **Planos de cartão fora de `/installment-plans`:** eles não têm lançamentos (RN-95), então a tela de parcelamentos mostraria "0 de N quitadas". As parcelas aparecem na fatura e na compra. Custo: uma lista à parte, se o usuário quiser ver todas as compras parceladas juntas.
3. **Renomear o cartão renomeia os lançamentos das faturas:** a descrição é derivada e não é editável à mão. Custo: nenhum dado se perde, porque a quitação guarda a própria descrição.
4. **Conta prevista não pode ser cartão:** a quitação recusaria essa conta (RN-15: "A conta usada não pode ser CREDIT_CARD"). Custo: nenhum.
5. **`creditCardId` na movimentação e o mês da fatura do lançamento tirado do vencimento:** são os links da tela. O vencimento da fatura cai sempre no mês dela (RN-92). Custo: um campo a mais na resposta.

## Review Focus

1. **Compra no dia do fechamento, com fechamento depois do vencimento** (fecha 28, vence 5) **e dia 31 em fevereiro:** a compra cai na fatura certa e a dica da tela concorda. → `InvoiceCalendarTest` (Task 1), `purchaseOnClosingDayGoesToNextInvoice` (Task 3) e `invoiceCalendar.test.ts` (Task 5)
2. **Duas compras ao mesmo tempo num cartão sem fatura:** uma fatura só, com as duas compras no total. → `concurrentPurchasesShareOneInvoice` (Task 3)
3. **Cancelar uma compra de uma fatura parcialmente paga:** é aceito se o total fica maior ou igual ao pago, e o lançamento passa a `PAID` quando o total fica igual ao pago. É recusado se o total fica abaixo do pago. → `cancelKeepsInvoiceAtOrAbovePaid` (Task 4)
4. **Todas as compras canceladas e depois uma compra nova:** o lançamento é cancelado com "Fatura sem lançamentos" e reaberto com o valor novo. → `zeroTotalCancelsAndNewPurchaseReopens` (Task 4)
5. **Mudar os dias com faturas existentes:** a compra que cai num mês já existente usa as datas gravadas, o mês novo usa os dias novos, e nenhuma compra muda de fatura. → `changingDaysKeepsExistingInvoices` (Task 3)

---

### Task 1: Banco, domínio e cálculos (V12)

**Files:**
- **Create:**
  - `backend/src/main/resources/db/migration/V12__cartao_de_credito.sql`;
  - em `card/domain/`: `CardBrand.java`, `CreditCard.java`, `Invoice.java`, `InvoiceItem.java` (`@Immutable`), `InvoiceCalendar.java` e `InvoiceStatus.java`;
  - em `card/infrastructure/`: `CreditCardRepository.java`, `InvoiceRepository.java` e `InvoiceItemRepository.java`.
- **Modify:**
  - `account/domain/AccountType.java` (`CREDIT_CARD`);
  - `schedule/domain/EntrySourceType.java` (`INVOICE`);
  - `schedule/domain/ScheduledEntry.java` (`invoiceId`);
  - `schedule/domain/InstallmentPlan.java` (`sourceType` com o enum novo `PlanSource` `MANUAL`/`CREDIT_CARD` e `transactionId`);
  - `ModuleBoundariesTest` (inclui `card`).
- **Test:**
  - `card/CardTablesTest.java`;
  - `card/InvoiceCalendarTest.java` e `card/InvoiceStatusTest.java`, sem Spring.

**Interfaces:**
- **Produces:**
  - `InvoiceCalendar`:
    - `static LocalDate dueDate(YearMonth month, int dueDay)`;
    - `static LocalDate closingDate(YearMonth month, int closingDay, int dueDay)`;
    - `static YearMonth firstMonth(LocalDate purchase, Function<YearMonth, LocalDate> closingOf)`, que testa de `YearMonth.from(purchase)` até +2.
  - `InvoiceStatus { OPEN, CLOSED, PARTIALLY_PAID, PAID, OVERDUE }`, com `static InvoiceStatus of(LocalDate today, LocalDate closing, LocalDate due, BigDecimal remaining, BigDecimal paid)`.
  - `CreditCard`:
    - `create(UUID tenantId, UUID accountId, CardBrand, BigDecimal limit, int closingDay, int dueDay)`;
    - `update(CardBrand, BigDecimal limit, int closingDay, int dueDay)`;
    - getters.
  - `Invoice`:
    - `create(UUID tenantId, UUID cardId, YearMonth month, LocalDate closing, LocalDate due)`, com total zero;
    - `setTotal(BigDecimal)`;
    - `getMonth()`, que devolve um `YearMonth`;
    - getters.
  - `InvoiceItem.create(UUID tenantId, UUID invoiceId, UUID transactionId, UUID installmentId, BigDecimal amount)`.
  - `ScheduledEntry`:
    - `fromInvoice(UUID tenantId, UUID createdBy, UUID invoiceId, String description, BigDecimal amount, LocalDate dueDate)`;
    - `followInvoice(BigDecimal total, BigDecimal paid, Instant now)`: total zero cancela com "Fatura sem lançamentos" se não está cancelado; total positivo reabre o cancelado, troca o valor e chama `applyPaid`;
    - `rename(String)` e `getInvoiceId()`.
  - `InstallmentPlan.forCardPurchase(UUID tenantId, UUID createdBy, UUID transactionId, String description, BigDecimal total, int count, LocalDate firstDueDate)`, `getSourceType()` e `getTransactionId()`.
  - Repositórios:
    - `CreditCardRepository`: `findByIdForUpdate(UUID)`, `findByAccountId(UUID)`, `findByAccountIdForUpdate(UUID)` e `findAllByOrderByCreatedAtAsc()`;
    - `InvoiceRepository`: `findByCreditCardIdOrderByReferenceMonthDesc(UUID)`, `findByCreditCardIdAndReferenceMonth(UUID, LocalDate)`, `findByCreditCardIdAndReferenceMonthIn(UUID, Collection<LocalDate>)` e `findAllByIdInForUpdate(Collection<UUID>)` (por id, `PESSIMISTIC_WRITE`);
    - `InvoiceItemRepository`: `findByTransactionIdIn(Collection<UUID>)` e `findByInvoiceIdIn(Collection<UUID>)`.

- [ ] **Step 1: Testes que falham.**
  - `InvoiceCalendarTest`:
    - `closesSameMonthWhenClosingBeforeDue`: fecha 3, vence 10 → março/2027 fecha 03/03 e vence 10/03;
    - `closesPreviousMonthOtherwise`: fecha 28, vence 5 → março/2027 fecha 28/02 e vence 05/03;
    - `missingDayIsLastDayOfMonth`: fecha 31, vence 10 → fevereiro/2027 fecha 31/01; fecha 30, vence 31 → fevereiro/2027 fecha 28/02 e vence 28/02;
    - `purchaseOnClosingDayGoesToNext`: fecha 3, vence 10, compra em 03/03/2027 → abril/2027; em 02/03 → março;
    - `lateClosingPurchase`: fecha 28, vence 5, compra em 28/02/2027 → abril/2027; em 27/02 → março;
    - `usesStoredClosingWhenGiven`: a função devolve uma data gravada diferente para um mês, e o resultado a respeita.
  - `InvoiceStatusTest`: um caso para cada situação, mais `paidWhenZeroAfterClosing` e `overdueWinsOverPartial`.
  - `CardTablesTest`, como `RecurrenceTablesTest`:
    - as três tabelas existem com RLS forçado;
    - a aplicação não tem `UPDATE` em `invoice_items` nem `DELETE` nas três;
    - `brand` inválido, `closing_day = 32` e `reference_month` no dia 2 são recusados;
    - um `INVOICE` com categoria é recusado;
    - um `CREDIT_CARD` em `installment_plans` sem `transaction_id` é recusado;
    - uma conta `CREDIT_CARD` é aceita.
- [ ] **Step 2: Rodar e ver falhar.** Run: `./mvnw -q test -Dtest='InvoiceCalendarTest,InvoiceStatusTest,CardTablesTest'`. Expected: falha de compilação ou das asserções.
- [ ] **Step 3: Implementar** a migração, as entidades, os enums e os repositórios, com as colunas de `ScheduledEntry` e de `InstallmentPlan` só de leitura depois de criadas.
- [ ] **Step 4: Rodar a suíte inteira.** Run: `./mvnw -q verify`. Expected: verde. `RlsCoverageTest` cobre as tabelas novas sozinho.
- [ ] **Step 5: Commit** "feat(cartao): tabelas, calendário e situação da fatura (V12)" e push.

### Task 2: Cadastro do cartão

**Files:**
- **Create:**
  - `card/application/`: `CreditCardService.java`, `CreditCardCommand.java`, `CreditCardResponse.java`, `InvoiceResponse.java`, `CardException.java`, `InvoiceBook.java` (pacote; fatura atual, mês da compra, rótulo do mês) e `InvoiceMonths.java` (pt-BR: `label(YearMonth)` → "março/2027"; `name(YearMonth)` → "março");
  - `card/api/`: `CreditCardController.java` e `CreditCardRequest.java`.
- **Modify:**
  - `account/application/AccountSummary.java` (`boolean creditCard`) e quem a constrói;
  - `AccountService`: `createCardAccount` e `renameCardAccount`, mais as recusas de cartão em `createAccount` e `updateAccount`;
  - `AccountException` (`cardAccount()` 409, `invalid(Map)` 400).
- **Test:** `card/CreditCardApiTest.java` e acréscimos em `account/AccountApiTest.java`.

**Interfaces:**
- **Consumes:** Task 1.
- **Produces:**
  - em `AccountService`, as duas com `Propagation.MANDATORY`:
    - `UUID createCardAccount(String name)`, com o mesmo 409 de nome repetido;
    - `void renameCardAccount(UUID accountId, String name)`, com 409 de conta arquivada e de nome repetido.
  - `CreditCardService`:
    - `list()`, que devolve `List<CreditCardResponse>` ordenada pelo nome;
    - `get(UUID)`, com as `invoices`;
    - `create(CreditCardCommand)` e `update(UUID, CreditCardCommand)`, que devolvem `CreditCardResponse`;
    - `invoice(UUID cardId, YearMonth month)`, que devolve `InvoiceResponse` com os itens; aqui eles ficam vazios até a Task 3.
  - `InvoiceBook`:
    - `YearMonth monthFor(CreditCard card, LocalDate purchase)`, que usa as datas gravadas;
    - `InvoiceResponse current(CreditCard, LocalDate today)`;
    - `String entryDescription(String cardName, YearMonth)`.
  - Rotas:
    - `GET /api/v1/credit-cards`;
    - `POST` (201);
    - `GET /{id}`;
    - `PUT /{id}`;
    - `GET /{id}/invoices/{month}`, em que um mês que não segue `aaaa-mm` dá 404.

- [ ] **Step 1: Testes que falham.**
  - `CreditCardApiTest`:
    - `createsCardAsCreditCardAccount`: depois do 201, `GET /accounts` traz a conta `CREDIT_CARD` com saldo 0;
    - a auditoria tem `CREDIT_CARD CREATE`;
    - `listShowsAvailableAndCurrentInvoice`: limite 5000, sem compras → `available` "5000.00" e `currentInvoice` com `entryId` nulo e as datas da RN-92 no relógio de teste;
    - `validationErrors`: um caso para cada campo, com as mensagens dos Global Constraints;
    - `duplicateNameWithAnotherAccount`: 409 com `name`;
    - `updateChangesDaysAndRenamesAccount`: auditoria `UPDATE` com antes e depois;
    - `archivedCardIsNotEdited`;
    - `unknownCardAndMonth404`.
  - `AccountApiTest`: `creditCardTypeIsRefusedOnAccounts` (`POST` dá 400 em `type`; `PUT` de conta de cartão dá 409; `PUT` para cartão dá 400) e `cardAccountArchivesWithZeroBalance`.
- [ ] **Step 2: Rodar e ver falhar.** Run: `./mvnw -q test -Dtest='CreditCardApiTest,AccountApiTest'`. Expected: FAIL (404 nas rotas novas).
- [ ] **Step 3: Implementar.** A conta e o cartão nascem na mesma transação. `active` e `name` vêm da conta (`AccountService.getAccount` e `listAccounts`); `available` = limite + `balance`.
- [ ] **Step 4: Rodar a suíte.** Run: `./mvnw -q verify`. Expected: verde.
- [ ] **Step 5: Commit** "feat(cartao): cadastro e edição do cartão" e push.

### Task 3: Compra no cartão, faturas e lançamento da fatura

**Files:**
- **Create:**
  - `transaction/application/CardPurchases.java` (interface, com os records `PurchaseRecord` e `PurchaseInfo`);
  - `card/application/CardPurchaseBook.java`;
  - `card/application/CardInvoiceDirectory.java`;
  - `schedule/application/CardInvoices.java` (interface + record `CardInvoice(UUID creditCardId, UUID accountId)`);
  - `schedule/application/InvoiceEntries.java`.
- **Modify:**
  - `TransactionService`, `TransactionRequest`, `TransactionCommand` (`Integer installmentCount`) e `TransactionResponse`;
  - `TransactionQueries.summaries` (`TransactionSummary` ganha `description` e `categoryId`);
  - `InstallmentService` (plano do cartão e a lista só com `MANUAL`) e `InstallmentPlanRepository`;
  - `EntryReferences` (conta de cartão);
  - `EntryResponse` e `EntryViews` (`invoiceId`, `creditCardId`);
  - `CreditCardService.invoice` (os itens).
- **Test:** `card/CardPurchaseTest.java`; `transaction/TransactionApiTest.java` (recusas de cartão); `schedule/ScheduledEntryApiTest.java` (conta de cartão).

**Interfaces:**
- **Consumes:** Tasks 1 e 2.
- **Produces:**
  - `CardPurchases`:
    - `PurchaseInfo purchased(UUID userId, PurchaseRecord purchase)`, com `MANDATORY`, chamado depois de gravar a compra. Recusa (400 em `date`) o item que cairia numa fatura cujo lançamento está `PAID`;
    - `void purchaseCanceled(UUID transactionId, String reason)`, implementado na Task 4; aqui pode ficar vazio;
    - `Map<UUID, PurchaseInfo> purchasesOf(Collection<UUID> transactionIds)`;
    - `PurchaseRecord(UUID transactionId, UUID accountId, BigDecimal amount, LocalDate date, String description, int installmentCount)`;
    - `PurchaseInfo(UUID creditCardId, int installmentCount, List<YearMonth> invoices)`.
  - `CardInvoices.cardsOf(Collection<UUID> invoiceIds)`, que devolve `Map<UUID, CardInvoice>`.
  - `InvoiceEntries`, em `schedule.application`:
    - `void follow(UUID userId, UUID invoiceId, String description, LocalDate dueDate, BigDecimal total)`, com `MANDATORY`. Trava o lançamento da fatura e cria-o quando falta e o total é positivo; se o total é menor que o pago, lança `IllegalStateException`;
    - `Map<UUID, InvoicePayment> paymentsOf(Collection<UUID> invoiceIds)`, com `InvoicePayment(UUID entryId, BigDecimal paid, EntryStatus status)`;
    - `void rename(Map<UUID, String> descriptionByInvoice)`.
  - `InstallmentService`, com `MANDATORY` nos dois primeiros:
    - `List<CardInstallment> createCardPlan(UUID userId, UUID transactionId, String description, BigDecimal total, List<LocalDate> dueDates)`, com `CardInstallment(UUID id, int number, BigDecimal amount)`;
    - `void cancelCardPlan(UUID transactionId, String reason)`;
    - `Map<UUID, int[]> cardInstallments(Collection<UUID> installmentIds)`, que devolve `{number, count}` de cada parcela.

- [ ] **Step 1: Testes que falham** (`CardPurchaseTest`, relógio de teste em 2027-01-15, cartão fecha 3, vence 10).
  - **À vista:**
    - `singlePurchaseGoesToNextInvoice`: 120,00 em 15/01 → um item em fevereiro/2027;
    - fevereiro/2027 tem total 120,00 e fecha 03/02;
    - `GET /scheduled-entries` traz "Fatura Nubank — fevereiro/2027" `INVOICE`, `OUT`, 120,00, vencendo 10/02, sem categoria e com `creditCardId`;
    - `GET /accounts` dá saldo −120,00, e o cartão dá `available` 4880,00;
    - a movimentação vem com `paymentMethod` `CREDIT_CARD`, `installmentCount` 1 e `invoices` `["2027-02"]`.
  - **Parcelada:**
    - `installmentsSpreadWithCentsOnFirst`: 1000,00 em 3x → fevereiro 333,34, março 333,33 e abril 333,33;
    - três lançamentos de fatura;
    - `GET /installment-plans` não traz o plano;
    - `GET /credit-cards/{id}/invoices/2027-03` traz o item "parcela 2 de 3" com a descrição e a categoria da compra.
  - **Datas e fatura:**
    - `purchaseOnClosingDayGoesToNextInvoice`: compra em 03/02 → março;
    - `secondPurchaseRaisesTheSameEntry`: o valor do lançamento passa a ser a soma;
    - `purchaseIntoPaidInvoiceIsRefused`: quita fevereiro inteira, e uma compra em 20/01 dá 400 em `date` com "fevereiro/2027";
    - `overLimitIsAccepted`;
    - `changingDaysKeepsExistingInvoices`: compra em 20/01 (fevereiro fecha 03/02); muda para fecha 10, vence 17; compra em 25/01 → fevereiro, com fechamento 03/02 ainda; compra em 05/02 → março, que fecha 10/03.
  - **Concorrência:** `concurrentPurchasesShareOneInvoice`: duas compras em threads, como em `concurrentGenerationsDoNotDuplicate` → uma fatura, com total igual à soma.
  - **Edição:** `editingPurchaseChangesOnlyDescriptionCategoryNotes`: os outros campos dão 400 com as mensagens; descrição e categoria mudadas aparecem no item da fatura.
  - **`TransactionApiTest`:**
    - `cardAccountRefusesIncomeTransferAndOpening`;
    - `installmentsOnlyOnCard`;
    - `installmentRange` (0 e 49);
    - `tooSmallInstallments` (0,05 em 10x);
    - `expenseDoesNotMoveToCard`.
  - **`ScheduledEntryApiTest`:** `cardIsNotAPlannedAccount`.
- [ ] **Step 2: Rodar e ver falhar.** Run: `./mvnw -q test -Dtest='CardPurchaseTest,TransactionApiTest,ScheduledEntryApiTest'`. Expected: FAIL.
- [ ] **Step 3: Implementar.**
  - **`CardPurchaseBook.purchased`:**
    1. trava o cartão pela conta;
    2. calcula os meses com `InvoiceBook.monthFor`;
    3. trava ou cria as faturas e grava-as com flush;
    4. confere a RN-97 por `InvoiceEntries.paymentsOf`;
    5. grava os itens, com o plano quando N > 1;
    6. grava com flush;
    7. recalcula o total de cada fatura (itens de compras `POSTED`, por `TransactionQueries.postedAmong`) e chama `InvoiceEntries.follow`.
  - **`TransactionService`:** confere as regras de cartão e o mínimo de 0,01 por parcela em `validate`, chama `purchased` depois do `saveNow` e audita com `installmentCount` e `invoices`. `responses()` preenche os campos novos com `purchasesOf`.
- [ ] **Step 4: Rodar a suíte.** Run: `./mvnw -q verify`. Expected: verde.
- [ ] **Step 5: Commit** "feat(cartao): compra à vista e parcelada nas faturas" e push.

### Task 4: Cancelar a compra e pagar a fatura

**Files:**
- **Modify:**
  - `CardPurchaseBook.purchaseCanceled`;
  - `TransactionService` (`cancelTransaction` chama `purchaseCanceled`; `createSettlement` faz a transferência; a edição da quitação mantém o destino);
  - `SettlementTransaction` (`UUID destinationAccountId`);
  - `SettlementService` (regras da fatura e destino por `CardInvoices`);
  - `ScheduleService` (409 em `INVOICE`);
  - `ScheduleException` e `CardException` (`belowPaid(String monthLabel)`).
- **Test:** `card/CardPaymentTest.java`.

**Interfaces:**
- **Consumes:** `CardPurchases`, `InvoiceEntries` e `CardInvoices` (Task 3).
- **Produces:** `SettlementTransaction(boolean receipt, UUID accountId, UUID destinationAccountId, BigDecimal amount, LocalDate date, String description, String paymentMethod, String notes, List<Map<String, Object>> allocations)`.

- [ ] **Step 1: Testes que falham** (`CardPaymentTest`).
  - **Pagamento:**
    - `payingInvoiceIsATransfer`: compras de 300,00 em fevereiro; quitação de 300,00 da conta "Banco";
    - a movimentação criada é `TRANSFER` de "Banco" para o cartão;
    - o lançamento fica `PAID`, o saldo do cartão volta a 0 e o do banco cai 300,00;
    - o total de despesas do mês em `/transactions` não muda com o pagamento.
  - **Pagamento parcial e cancelado:** `partialPaymentThenCancelReopens`:
    - paga 100,00, e a fatura fica `PARTIALLY_PAID`. Com o relógio depois do vencimento, fica `OVERDUE`;
    - cancelar o pagamento leva a fatura a `CLOSED` antes do vencimento e a `OVERDUE` depois.
  - **Recusas da quitação:** `invoiceSettlementRules`: fatura com outro lançamento, juros, desconto e conta que paga sendo cartão dão 400 com as mensagens.
  - **Lançamento da fatura:** `invoiceEntryIsNotEditedOrCanceled` dá 409 nos dois.
  - **Cancelar compras:**
    - `cancelKeepsInvoiceAtOrAbovePaid`: compras de 200,00 e 100,00; pagamento de 200,00. Cancelar a de 100,00 é aceito, e o lançamento passa a `PAID` com valor 200,00. Cancelar a de 200,00 dá 409 com "fevereiro/2027";
    - `cancelingInstallmentPurchase`: cancela o plano (`CANCELED`, motivo "Compra cancelada: …"), e os itens ficam gravados, mas fora dos totais. Na fatura, aparecem com `canceled: true`;
    - `zeroTotalCancelsAndNewPurchaseReopens`: o lançamento fica `CANCELED` ("Fatura sem lançamentos") e uma compra nova o reabre como `PENDING` com o valor dela.
  - **Situação:** `statusLifecycle`: `OPEN`, `CLOSED`, `PARTIALLY_PAID`, `PAID` e `OVERDUE`, avançando o relógio.
- [ ] **Step 2: Rodar e ver falhar.** Run: `./mvnw -q test -Dtest=CardPaymentTest`. Expected: FAIL.
- [ ] **Step 3: Implementar.**
  - **`purchaseCanceled`:**
    1. sai se a movimentação não tem itens;
    2. trava o cartão e as faturas;
    3. recalcula os totais, com a compra já gravada como cancelada;
    4. recusa com `belowPaid` se algum total fica abaixo do pago;
    5. cancela o plano com o motivo;
    6. chama `follow`.
  - **Na quitação:** trava a conta de destino com as outras, em ordem de id.
- [ ] **Step 4: Rodar a suíte.** Run: `./mvnw -q verify`. Expected: verde.
- [ ] **Step 5: Commit** "feat(cartao): cancelar compra e pagar a fatura" e push.

### Task 5: Frontend — tipos, APIs, calendário e cartões em Contas

**Files:**
- **Create:**
  - `services/creditCardApi.ts`;
  - `modules/cards/`: `invoiceCalendar.ts` (+ test), `cardLabels.ts` (bandeiras, situações, `monthLabel(month, today)`), `cardFixtures.ts`, `CardList.tsx`, `CreditCardFormPage.tsx` (+ test) e `Cards.module.css`.
- **Modify:**
  - `services/types.ts`;
  - `AccountsPage.tsx` (+ test): cartões fora da lista e do total; seção "Cartões de crédito";
  - `HomePage.tsx` (+ test): total sem cartões;
  - `accountTypes.ts`: `CREDIT_CARD` fora das opções do formulário de conta;
  - `App.tsx`: rotas;
  - `AppLayout.tsx` (+ test): "Contas" ativo em `/cartoes`.

**Interfaces:**
- **Produces:**
  - `invoiceCalendar.ts`:
    - `dueDate(month: string, dueDay: number): string`;
    - `closingDate(month, closingDay, dueDay): string`;
    - `firstMonth(purchase: string, closingOf: (month: string) => string): string`;
    - `purchaseMonths(card: CreditCard, purchase: string, count: number): string[]`, que usa `currentInvoice` como data gravada do mês dela;
    - os meses são "aaaa-mm".
  - `creditCardApi`: `listCards()`, `getCard(id)`, `createCard(input)`, `updateCard(id, input)` e `getInvoice(cardId, month)`.
  - Tipos:
    - `CardBrand`, `CreditCard`, `CreditCardInput`, `Invoice`, `InvoiceItem` e `InvoiceStatus`;
    - `Transaction` ganha `installmentCount`, `creditCardId` e `invoices`; `TransactionInput` ganha `installmentCount?`;
    - `ScheduledEntry` ganha `invoiceId` e `creditCardId`; `EntrySourceType` ganha `'INVOICE'`; `AccountType` ganha `'CREDIT_CARD'`.

- [ ] **Step 1: Testes que falham.**
  - `invoiceCalendar.test.ts`: os mesmos casos de `InvoiceCalendarTest`.
  - `AccountsPage.test.tsx`:
    - o cartão não entra no "Saldo total" nem na lista de contas;
    - a seção mostra "Fatura atual R$ 0,00 · fecha 03/02" e "Disponível R$ 5.000,00 de R$ 5.000,00";
    - vazio "Nenhum cartão ainda.".
  - `CreditCardFormPage.test.tsx`: a dica da próxima fatura muda com os dias; os erros de campo do servidor aparecem; a edição mostra o aviso dos dias.
  - `HomePage.test.tsx`: total sem cartão.
  - `AppLayout.test.tsx`: `aria-current` em "Contas" na rota `/cartoes/x`.
- [ ] **Step 2: Rodar e ver falhar.** Run: `npm test -- --run`. Expected: FAIL nos testes novos.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4: Rodar tudo.** Run: `npm test -- --run && npm run lint && npm run build`. Expected: verde, sem avisos.
- [ ] **Step 5: Commit** "feat(frontend): cartões em Contas e formulário do cartão" e push.

### Task 6: Frontend — página do cartão e fatura

**Files:**
- **Create:** `modules/cards/CreditCardPage.tsx` e `modules/cards/InvoicePage.tsx`, cada um com test.

- [ ] **Step 1: Testes que falham.**
  - `CreditCardPage.test.tsx`:
    - destaque da fatura atual com a situação;
    - "Nova compra" vai para `/movimentacoes/nova?tipo=EXPENSE&conta={accountId}`;
    - a lista de faturas tem "Pagar" só onde há restante, levando a `/previstos/quitar?ids={entryId}`;
    - "Arquivar" com saldo diferente de zero mostra o 409;
    - arquivado mostra "Reativar".
  - `InvoicePage.test.tsx`:
    - totais e itens com "parcela 2 de 3" e o nome da categoria;
    - item cancelado com "Cancelada";
    - "Pagar fatura" só com restante;
    - 404 mostra "Fatura não encontrada".
- [ ] **Step 2: Rodar e ver falhar.** Run: `npm test -- --run`. Expected: FAIL.
- [ ] **Step 3: Implementar.** A lista de faturas é de duas linhas no celular e ganha colunas a partir de 720 px.
- [ ] **Step 4: Rodar tudo.** Run: `npm test -- --run && npm run lint && npm run build`. Expected: verde.
- [ ] **Step 5: Commit** "feat(frontend): página do cartão e da fatura" e push.

### Task 7: Frontend — compra, lançamento da fatura e quitação

**Files:**
- **Modify (cada um com test):** `TransactionFormPage.tsx`, `ScheduledEntriesPage.tsx`, `ScheduledEntryFormPage.tsx` e `SettlementPage.tsx`.

- [ ] **Step 1: Testes que falham.**
  - **`TransactionFormPage.test.tsx`:**
    - `EXPENSE` com cartão mostra "Parcelas" e esconde o meio de pagamento;
    - a dica "Cai na fatura de fevereiro (vence 10/02)" aparece, e com 10x, "Cai nas faturas de fevereiro a novembro: 10x de R$ 120,00";
    - acima do disponível, aparece o aviso;
    - o envio leva `installmentCount` e `paymentMethod: null`;
    - receita e transferência não oferecem cartões;
    - a edição da compra trava valor, data, conta e parcelas, e mostra o aviso e os links "Faturas:".
  - **`ScheduledEntriesPage.test.tsx`:** a linha da fatura tem link para `/cartoes/{creditCardId}/faturas/2027-02`.
  - **`ScheduledEntryFormPage.test.tsx`:** o lançamento `INVOICE` mostra o aviso, "Ver fatura" e nenhum formulário.
  - **`SettlementPage.test.tsx`:**
    - a fatura sem "Juros ou desconto";
    - as contas de cartão fora da lista;
    - a fatura junto de outro lançamento mostra o aviso e nenhum formulário.
- [ ] **Step 2: Rodar e ver falhar.** Run: `npm test -- --run`. Expected: FAIL.
- [ ] **Step 3: Implementar.** O formulário carrega `listCards()` junto com contas e categorias.
- [ ] **Step 4: Rodar tudo.** Run: `npm test -- --run && npm run lint && npm run build`. Expected: verde.
- [ ] **Step 5: Commit** "feat(frontend): compra no cartão, fatura em A pagar e quitação da fatura" e push.

### Depois das tasks

- Atualizar `docs/database.md` §3.8 (Ruling 1) e `docs/architecture.md` §10.6 (respostas com `creditCardId`).
- Fumaça HTTP no banco de desenvolvimento (V12): cartão, compra à vista e parcelada, fatura, pagamento parcial, cancelamentos e as recusas.
- Revisão de telas em 360 px e 1280 px, com capturas.
- Revisão final do branch (opus) e uma passada de correções.
- PR #7 com base em `fase-4-recorrencias-parcelamentos`.
