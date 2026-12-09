# Fase 6 — Dashboard e agenda — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A visão geral vira o dashboard da RN-40 e "A pagar e receber" ganha a agenda mensal da RN-41, com o saldo previsto da RN-42.

**Architecture:**
- **Módulo novo `dashboard`** (`application` e `api`), sem tabelas. Ele só lê, pelos serviços públicos de `account`, `transaction`, `schedule` e `tenant`.
- **Novos métodos nos outros módulos.** Cada um devolve só tipos de `application`, para respeitar as fronteiras:
  - `account`: o saldo das contas ativas que não são cartão;
  - `transaction`: totais de um período e despesas por categoria (RN-17);
  - `schedule`: os lançamentos em aberto com o restante, os próximos e os de um período.
- **Cálculos (atrasados, próximos dias, saldo previsto):** ficam em `DashboardService`, sobre a lista de lançamentos em aberto (escala pessoal).
- **Frontend:**
  - gráficos em SVG próprio (decisão 88), cada um com uma tabela acessível;
  - a agenda é uma aba em `ScheduleNav`.

**Tech Stack:** Java 21, Spring Boot 4.2, PostgreSQL 18 (RLS), React 19 + Vite + TypeScript, Vitest + RTL.

**Spec:** `docs/architecture.md` §10.7 e §12 itens 26 e 83–90; `docs/business-rules.md` RN-17, RN-40, RN-41, RN-42 e RN-80.

## Global Constraints

- **"Hoje":** `TenantService.today(tenant)`. O mês atual é o de hoje.
- **Valores:** strings decimais com 2 casas, como no resto da API.
- **Saldo nas contas:** Σ saldo das contas ativas com tipo diferente de `CREDIT_CARD`.
- **Faturas em aberto:** Σ restante dos lançamentos `INVOICE` com status `PENDING` ou `PARTIALLY_PAID`, qualquer que seja o vencimento.
- **Receitas e despesas do mês:** os mesmos números de `GET /transactions?from&to` (`totals`).
- **Atrasados:** lançamentos em aberto com vencimento < hoje. Devolvem `count` e `amount` (o restante), separados em `payable` (OUT) e `receivable` (IN).
- **Próximos dias:**
  - `next7`: vencimento entre hoje e hoje + 7, inclusive;
  - `next30`: vencimento entre hoje e hoje + 30, inclusive;
  - cada um com `payable` e `receivable` (restante).
- **Saldo previsto em D:** saldo nas contas + Σ restante IN em aberto com vencimento ≤ D − Σ restante OUT em aberto com vencimento ≤ D.
  - No dashboard, `projectedDate` é o último dia do mês atual.
  - Na agenda, `projection` tem um ponto por dia, de max(hoje, 1º dia do mês) até o último dia do mês. Mês passado: lista vazia.
- **Despesas por categoria do mês:**
  - `EXPENSE` não cancelada com categoria: soma o valor na categoria;
  - quitação `EXPENSE`: cada alocação soma valor + juros − desconto na categoria do lançamento quitado;
  - alocação sem categoria fica de fora;
  - ordem decrescente de valor e, no empate, por id.
- **Fluxo:** 6 meses, o mais antigo primeiro, com o atual por último. `month` no formato "aaaa-mm".
- **Próximos lançamentos:** até 5, a pagar e a receber, em aberto, por vencimento crescente e depois id.
- **Agenda:** lançamentos com vencimento no mês, sem os `CANCELED`, por vencimento e depois id. `month` inválido dá 400 no campo `month`, "Use o formato aaaa-mm.".
- **Textos da tela:**
  - **Cartões:** "Saldo nas contas", "Faturas em aberto", "Receitas do mês" e "Despesas do mês".
  - **Atrasados:**
    - faixa "{n} atrasado(s)", com "· {valor} a pagar" e "· {valor} a receber";
    - o link vai para `/previstos?situacao=atrasados`.
  - **Próximos dias:**
    - título "Próximos dias" e colunas "7 dias" e "30 dias";
    - linhas "A pagar" e "A receber";
    - "Saldo previsto em dd/mm".
  - **Gráficos e listas:**
    - "Fluxo dos últimos 6 meses", com a legenda "Receitas" e "Despesas";
    - "Despesas do mês por categoria", com "Outras" e o vazio "Nenhuma despesa neste mês.";
    - "Próximos lançamentos", com o link "Ver agenda" e o vazio "Nada em aberto.".
  - **Agenda:**
    - aba "Agenda";
    - título do mês "dezembro de 2026", com os botões "Mês anterior" e "Próximo mês";
    - dias da semana D S T Q Q S S;
    - título do dia "Quarta, 9 de dezembro";
    - "Saldo previsto no fim do dia: {valor}";
    - vazio do dia "Nada neste dia.";
    - botões "Pagar" e "Receber".
- **Commits:** em pt-BR, um por passo lógico, com push. Nada no `main`.

## Review Focus

1. **Quitação com juros e desconto no mês:** entra nas despesas por categoria pela categoria do lançamento, com o valor em dinheiro, e não some do total. → `expensesByCategorySplitsSettlements` (Task 1)
2. **Fatura do cartão:**
   - entra nas faturas em aberto, nos próximos dias e no saldo previsto como a pagar;
   - o pagamento dela (transferência) não entra nas despesas;
   - a compra entra no mês da compra.
   → `cardInvoiceCountsOnceEverywhere` (Task 1)
3. **Atrasado e futuro no saldo previsto:** o atrasado entra desde o primeiro dia, e o futuro só a partir do vencimento. → `projectionAddsEachEntryOnItsDay` (Task 2)
4. **Virada do dia em Campo Grande:** às 22:30 de Campo Grande, 02:30 UTC do dia seguinte, "hoje" é o dia de Campo Grande. → `usesTheSpaceToday` (Task 2)
5. **Mês da agenda no celular:** o calendário de 7 colunas cabe em 360 px, e o dia escolhido mostra os lançamentos certos. → captura em 360 px na revisão de telas e `AgendaPage.test.tsx` (Task 5)

---

### Task 1: Backend — dashboard

**Files:**
- **Create:** `dashboard/application/DashboardService.java`, `DashboardResponse.java`, `DashboardException.java` e `dashboard/api/DashboardController.java`.
- **Modify:**
  - `AccountService` (`activeBalance()`);
  - `TransactionService` (`totalsBetween` e `expensesByCategory`);
  - `ScheduleService` (`openEntries`, `upcoming` e `calendar`);
  - `ModuleBoundariesTest` (`dashboard`).
- **Test:** `dashboard/DashboardApiTest.java`.

**Interfaces:**
- `AccountService.activeBalance()`, que devolve `BigDecimal`, em leitura.
- Em `TransactionService`:
  - `record PeriodTotals(BigDecimal income, BigDecimal expense)`;
  - `PeriodTotals totalsBetween(LocalDate from, LocalDate to)`;
  - `Map<UUID, BigDecimal> expensesByCategory(LocalDate from, LocalDate to)`.
- Em `ScheduleService`:
  - `record OpenEntry(UUID id, boolean receivable, boolean invoice, LocalDate dueDate, BigDecimal remaining)`;
  - `List<OpenEntry> openEntries()`;
  - `List<EntryResponse> upcoming(int limit)`;
  - `List<EntryResponse> calendar(LocalDate from, LocalDate to)`.
- `GET /api/v1/dashboard`, que devolve `DashboardResponse`, conforme §10.7.

- [ ] **Step 1: Testes que falham** (`DashboardApiTest`, relógio em 2027-01-15).
  - **Cenário:**
    - "Banco" com saldo inicial de 1000 em 01/12/2026;
    - receita de 5000 (Salário) em 05/01;
    - despesa de 200 (Moradia) em 06/01;
    - "Aluguel atrasado": a pagar, 150, vence 10/01;
    - "Internet": a pagar, 100, vence 20/01;
    - "Freela": a receber, 500, vence 05/02;
    - "Feira": a pagar, 100, categoria Alimentação, vence 12/01, quitado em 12/01 com valor 70, juros 15 e desconto 5 (80 em dinheiro);
    - cartão Nubank (fecha 3, vence 10) com compra de 300 (Alimentação) em 15/01;
    - transferência de 50 do Banco para uma conta "Carteira".
  - **`dashboardNumbers`:**
    - `balance` "5720.00": 1000 + 5000 − 200 − 80 − 50 + 50 (a Carteira entra; o cartão não);
    - `openInvoices` "300.00";
    - `income` "5000.00" e `expense` "580.00" (200 + 80 + 300);
    - `overdue.payable` com `count` 2 e `amount` "180.00" (Aluguel 150 + o restante de 30 da Feira, que venceu em 12/01);
    - `next7.payable` "100.00", `next30.payable` "400.00" (Internet 100 + fatura 300 em 10/02; os atrasados ficam de fora) e `next30.receivable` "500.00";
    - `projectedDate` "2027-01-31" e `projectedBalance` "5440.00" (5720 − 180 − 100; nem a fatura nem o Freela vencem até lá);
    - `monthlyFlow` com 6 meses de "2026-08" a "2027-01", e o último com 5000 e 580;
    - `upcoming[0]` é o "Aluguel atrasado".
  - **`expensesByCategorySplitsSettlements`:** Alimentação 380 (80 + 300) antes de Moradia 200.
  - **`cardInvoiceCountsOnceEverywhere`:** pagar 300 da fatura (transferência) não muda `expense`; `openInvoices` vai a "0.00"; `balance` cai para "5420.00".
  - **`dashboardIsPerSpace`:** outro usuário vê zeros.
- [ ] **Step 2: Rodar e ver falhar.** Run: `./mvnw -q test -Dtest=DashboardApiTest`. Expected: FAIL (404).
- [ ] **Step 3: Implementar.**
- [ ] **Step 4: Rodar a suíte.** Run: `./mvnw -q verify`. Expected: verde.
- [ ] **Step 5: Commit** "feat(dashboard): números da visão geral" e push.

### Task 2: Backend — agenda e saldo previsto por dia

**Files:**
- **Modify:** `DashboardService` e `DashboardController` (`GET /api/v1/agenda`).
- **Create:** `AgendaResponse.java`.
- **Test:** `dashboard/AgendaApiTest.java`.

- [ ] **Step 1: Testes que falham**, com o cenário da Task 1.
  - **`agendaListsTheMonth`:** em janeiro, todos os lançamentos do mês, sem o cancelado, por vencimento, incluindo o quitado.
  - **`projectionAddsEachEntryOnItsDay`:**
    - os dias vão de 15/01 a 31/01;
    - 15/01 = 5720 − 180 = 5540 (os atrasados entram desde o primeiro dia);
    - 20/01 = 5440.
  - **`pastMonthHasNoProjection`:** dezembro/2026 dá `projection` vazia.
  - **`invalidMonth`:** "2027-13" dá 400 no campo `month`.
  - **`usesTheSpaceToday`:** com o relógio em 2027-01-16T02:30Z, o primeiro dia da projeção é 15/01.
- [ ] **Step 2: Rodar e ver falhar.** Expected: FAIL.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4: Rodar a suíte.** Expected: verde.
- [ ] **Step 5: Commit** "feat(dashboard): agenda com saldo previsto por dia" e push.

### Task 3: Frontend — dashboard (números, atrasados, próximos dias, próximos lançamentos)

**Files:**
- **Create:** `services/dashboardApi.ts`, `modules/dashboard/dashboardFixtures.ts` e `modules/dashboard/Dashboard.module.css`.
- **Modify:** `types.ts` (`Dashboard`, `Agenda`) e `pages/HomePage.tsx`, com test.

- [ ] **Step 1: Testes que falham** (`HomePage.test.tsx`):
  - os 4 cartões com os valores;
  - a faixa "2 atrasados · R$ 180,00 a pagar", com link;
  - "Próximos dias" com 7 e 30 dias e "Saldo previsto em 31/01";
  - "Próximos lançamentos", com o primeiro sendo o atrasado e link para a agenda;
  - sem atrasados, nada de faixa;
  - os atalhos continuam.
- [ ] **Step 2: Ver falhar.** **Step 3: Implementar.** **Step 4:** `npm test -- --run && npm run lint && npm run build`. **Step 5: Commit** e push.

### Task 4: Frontend — gráficos

**Files:**
- **Create:** `modules/dashboard/FlowChart.tsx` e `modules/dashboard/CategoryBars.tsx`, com tests. Carregar o skill `dataviz` antes.
- **Modify:** `HomePage.tsx`.

- [ ] **Step 1: Testes que falham:**
  - o fluxo tem 6 grupos com os meses abreviados ("ago" … "jan") e uma tabela acessível com receitas e despesas de cada mês;
  - as categorias mostram as 6 maiores com nome e valor, e "Outras" somando o resto;
  - sem despesas, aparece "Nenhuma despesa neste mês.".
- [ ] **Step 2–5:** como na Task 3.

### Task 5: Frontend — agenda

**Files:**
- **Create:** `modules/schedule/AgendaPage.tsx`, com test, e `modules/schedule/agendaCalendar.ts`, com test (as semanas do mês).
- **Modify:** `ScheduleNav.tsx` (aba "Agenda"), `App.tsx` (rota `previstos/agenda`, antes de `previstos/:id`) e `Schedule.module.css`.

- [ ] **Step 1: Testes que falham:**
  - `agendaCalendar.test.ts`: dezembro/2026 começa numa terça e tem 5 semanas; fevereiro/2027 tem 28 dias;
  - `AgendaPage.test.tsx`:
    - abre no mês de `today` com o dia de hoje escolhido;
    - mostra "Saldo previsto no fim do dia";
    - clicar noutro dia mostra os lançamentos dele, com "Pagar" levando a `/previstos/quitar?ids=`;
    - a fatura leva à página dela;
    - "Mês anterior" pede `month` anterior;
    - dia sem nada mostra "Nada neste dia.".
- [ ] **Step 2–5:** como na Task 3.

### Depois das tasks

- Revisão de telas em 360 px e 1280 px.
- Revisão final do branch.
- PR #8 com base em `fase-5-cartao-de-credito`.
- Atualizar a prévia na VPS (`deploy-fase5`, workflow e `vps_docker_update`).
