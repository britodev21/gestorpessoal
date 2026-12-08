# Fase 4 — Recorrências e parcelamentos — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Recorrências que geram os lançamentos previstos sozinhas (na criação, na alteração e num job diário) e parcelamentos de boleto ou carnê com um lançamento a pagar por parcela, com as telas dentro de "A pagar e receber".

**Architecture:**
- **Tudo no módulo `schedule`**, dono de `scheduled_entries`: as regras e os planos só existem para gerar lançamentos previstos. Pastas de sempre (`domain`, `infrastructure`, `application`, `api`).
- **Cálculos puros no domínio:** `RecurrenceSchedule` (datas da RN-21) e `InstallmentSplit` (RN-32, RN-33), testados sem Spring. O frontend repete os mesmos cálculos para a prévia (decisão 69).
- **Geração:** `RecurrenceGenerator` trava a regra, insere cada ocorrência com `ON CONFLICT DO NOTHING` (RN-22) e avança `next_occurrence`. O `RecurrenceJob` (`@Scheduled`, 03:00 de Campo Grande) roda a geração de cada espaço ativo na própria transação, com o tenant no contexto antes de ela abrir.
- **Respostas de lançamento** passam a sair de um único montador, `EntryViews`, que junta o quitado (`EntryBalances`) e a origem (parcela e plano).

**Tech Stack:** Java 21, Spring Boot 4.2, Hibernate 7, Flyway, PostgreSQL 18 (RLS forçado), React 19 + Vite + TypeScript, Vitest + RTL.

**Spec:** `docs/architecture.md` §10.5 e §12 itens 13, 14, 17–19, 23 e 64–71; `docs/business-rules.md` RN-20 a RN-27, RN-30 a RN-37, RN-02, RN-13, RN-14, RN-70, RN-80; `docs/database.md` §3.4 (`scheduled_entries`), §3.5 e §5.

## Global Constraints

- **Migração V11 (`V11__recorrencias_parcelamentos.sql`):**
  - `recurrence_rules`, `installment_plans` e `installments` como em `database.md` §3.5, sem `transaction_id`, `loan_contract_id`, `principal_amount` e `interest_amount` (fases seguintes);
  - CHECKs: `direction IN ('OUT','IN')`, `amount > 0`, `frequency IN ('DAILY','WEEKLY','MONTHLY','YEARLY')`, `interval_count BETWEEN 1 AND 99`, `end_date IS NULL OR end_date >= start_date`; plano: `source_type IN ('MANUAL')`, `category_id IS NOT NULL` para `MANUAL`, `total_amount > 0`, `installment_count BETWEEN 1 AND 480`, `status IN ('ACTIVE','CANCELED')`, `(status = 'CANCELED') = (canceled_at IS NOT NULL)`, `status <> 'CANCELED' OR cancel_reason IS NOT NULL`; parcela: `number >= 1`, `amount > 0`, UQ `(installment_plan_id, number)`;
  - `scheduled_entries` ganha `recurrence_rule_id`, `recurrence_date` e `installment_id` (FKs compostas, `installment_id` único); `source_type IN ('MANUAL','RECURRENCE','INSTALLMENT')`; os CHECKs de §3.4 para recorrência e parcela, mais `(recurrence_rule_id IS NULL) = (recurrence_date IS NULL)` e `source_type <> 'INSTALLMENT' OR direction = 'OUT'`; índice único parcial `(recurrence_rule_id, recurrence_date) WHERE recurrence_rule_id IS NOT NULL`;
  - RLS forçado nas três tabelas novas; `REVOKE UPDATE ON installments`; nenhuma recebe `DELETE`.
- **Geração (RN-20 a RN-24):** horizonte `app.recurrences.horizon-days` (padrão 60) contado do "hoje" do fuso do espaço. A primeira ocorrência de uma regra nova é a primeira em ou depois de `max(start_date, hoje)`. Job: `app.recurrences.cron` (padrão `0 0 3 * * *`, zona `America/Campo_Grande`; `-` desliga, usado no perfil de teste). O lançamento gerado tem `created_by` = autor da regra e não é auditado (decisão 67).
- **Datas (RN-21, RN-33):** ocorrência k = `start_date` + k × `interval_count` unidades, sempre calculada a partir do início (`plusMonths`/`plusYears` do Java já usam o último dia do mês).
- **Vigência:** "fora da vigência" compara `recurrence_date`, não o vencimento atual (RN-27 deixa mudar o vencimento). Encerrar = `is_active = false`, `next_occurrence = null`; a opção cancela as ocorrências `PENDING` com `recurrence_date >= hoje`. Antecipar o fim cancela as `PENDING` com `recurrence_date > end_date`. "Aplicar aos pendentes" muda as `PENDING` com `due_date >= hoje`.
- **Parcelas (RN-30 a RN-35):** com o total, base = total ÷ N truncado em centavos e a 1ª leva o resto; com a parcela, total = parcela × N. Descrição do lançamento `"{descrição} ({k}/{N})"`. Cancelar o plano cancela as entradas `PENDING` com o motivo `"Parcelamento cancelado: {motivo}"`, cortado em 255.
- **Situação do plano (decisão 70):** `CANCELED` se cancelado; `FINISHED` se nenhum lançamento em aberto (`PENDING`/`PARTIALLY_PAID`); senão `ACTIVE`. `paidCount` = lançamentos `PAID`. `nextDueDate` = menor vencimento em aberto.
- **Travas:** regra ou plano (`FOR UPDATE`) antes dos lançamentos (`FOR UPDATE`, em ordem de id); a quitação nunca trava regra nem plano, então não há ordem invertida.
- **Auditoria:** `RECURRENCE_RULE` (`CREATE`, `UPDATE`, `END`) e `INSTALLMENT_PLAN` (`CREATE` com as parcelas no depois, `CANCEL`). Lançamento mudado ou cancelado em lote: um `UPDATE` ou `CANCEL` de `SCHEDULED_ENTRY` cada.
- **Mensagens da API:**
  - 404: "Recorrência não encontrada" / "A recorrência não existe."; "Parcelamento não encontrado" / "O parcelamento não existe.";
  - 409: "Recorrência encerrada" / "Uma recorrência encerrada não pode ser alterada."; "Parcelamento cancelado" / "Este parcelamento já foi cancelado.";
  - recorrência: `direction` "Escolha se é a pagar ou a receber.", `description` "Informe a descrição." e "Use no máximo 255 caracteres.", `amount` "Informe o valor." e "O valor deve ser maior que zero.", `categoryId` como nos lançamentos, `accountId` como nos lançamentos, `frequency` "Escolha a frequência.", `intervalCount` "Use um intervalo de 1 a 99.", `startDate` "Informe o início.", `endDate` "O fim não pode ser antes do início." e, ao criar, "O fim não pode estar no passado.";
  - alteração da regra: `direction` "A direção não muda.", `frequency` "A frequência não muda.", `intervalCount` "O intervalo não muda.", `startDate` "O início não muda.";
  - parcelamento: `description` "Informe a descrição." e "Use no máximo 240 caracteres." (cabe o " (480/480)"), `totalAmount` "Informe o valor total ou o valor da parcela.", "Informe só um: o valor total ou o valor da parcela." e "Cada parcela ficaria abaixo de R$ 0,01.", `installmentAmount` "O total passa do limite.", `installmentCount` "Informe o número de parcelas." e "Use de 1 a 480 parcelas.", `firstDueDate` "Informe o primeiro vencimento.", `categoryId` "Escolha a categoria." e "Escolha uma categoria de despesa.", cancelamento `reason` "Informe o motivo.".
- **Textos da tela:**
  - navegação em `/previstos`, `/previstos/recorrencias` e `/previstos/parcelamentos`: "Lançamentos", "Recorrências", "Parcelamentos" (título "A pagar e receber");
  - recorrências: botão "Nova recorrência"; linha com a frase da agenda e "Próxima: dd/mm/aaaa" ou "Sem próximas"; seção recolhida "Encerradas (N)"; vazio "Nenhuma recorrência ainda.";
  - formulário: títulos "Nova recorrência", "Editar recorrência", "Recorrência encerrada"; campos "Descrição", "Valor", "Categoria", "Conta prevista" ("Nenhuma"), "Frequência" ("Diária", "Semanal", "Mensal", "Anual"), "A cada", "Início", "Fim (opcional)"; prévia "Próximas: …"; aviso de início no passado "As datas antes de hoje não são geradas. Se alguma ainda precisa ser paga, cadastre-a como lançamento."; opções "Aplicar também aos lançamentos pendentes a partir de hoje" e "Cancelar os lançamentos pendentes depois do novo fim"; seção "Lançamentos gerados"; botão "Encerrar recorrência" com a opção "Cancelar os lançamentos pendentes a partir de hoje" e "Confirmar encerramento"; botão "Salvar";
  - frases da agenda: "Todo dia" / "A cada N dias"; "Toda semana, às segundas" / "A cada N semanas, às segundas" (domingos … sábados); "Todo mês, dia 5" / "A cada N meses, dia 5" (dia 29 a 31: "dia 31 ou o último do mês"); "Todo ano, em 5 de março" / "A cada N anos, em 5 de março";
  - parcelamentos: botão "Novo parcelamento"; linha "k de N quitadas", "Próximo vencimento dd/mm/aaaa", etiquetas "Ativo", "Concluído", "Cancelado"; vazio "Nenhum parcelamento ainda.";
  - formulário: título "Novo parcelamento"; "Informar" com "Valor total" e "Valor da parcela"; "Parcelas", "Primeiro vencimento", "Categoria", "Conta prevista"; prévia "Prévia das parcelas" e, acima de 12, "e mais N parcelas até dd/mm/aaaa"; botão "Criar parcelamento";
  - detalhe: colunas "Parcela", "Vencimento", "Valor", "Situação"; o contratado aparece como "(era …)" quando mudou; botão "Cancelar parcelamento" com "Motivo do cancelamento" e "Confirmar cancelamento"; cancelado mostra "Cancelado: {motivo}";
  - lançamento: ícone de repetição com nome acessível "Recorrente"; origem "Gerado pela recorrência {descrição}" ou "Parcela k de N de {descrição}", com link.
- **Rotas:** `/previstos/recorrencias`, `/previstos/recorrencias/nova` (`?direcao=IN`), `/previstos/recorrencias/:id`, `/previstos/parcelamentos`, `/previstos/parcelamentos/novo`, `/previstos/parcelamentos/:id` (declaradas antes de `/previstos/:id`).
- Commits em pt-BR, um por passo lógico, com push. Nada no `main`.

## Review Focus

1. **Duas gerações da mesma regra ao mesmo tempo** (job e alteração, ou dois jobs): nenhuma ocorrência duplicada. → `concurrentGenerationsDoNotDuplicate` (Task 3)
2. **Regra mensal no dia 31 ou anual em 29/02:** o mês curto usa o último dia e o seguinte volta ao dia original; a prévia da tela dá as mesmas datas. → `RecurrenceScheduleTest.monthlyOn31ClampsAndReturns`, `yearlyOnLeapDay` (Task 1) e `recurrenceSchedule.test.ts` (Task 6)
3. **Virada do dia no fuso do espaço:** às 22:30 de Campo Grande (02:30 UTC do dia seguinte), "hoje" ainda é o dia de Campo Grande, para o início e para o horizonte. → `generationUsesTheSpaceToday` (Task 3)
4. **Antecipar o fim com lançamentos quitados, parciais e pendentes depois do novo fim:** só os pendentes sem quitação são cancelados. → `anticipatingTheEndCancelsOnlyPendingWhenAsked` (Task 4)
5. **Cancelar um parcelamento com uma parcela parcialmente quitada:** ela fica, as pendentes são canceladas, e o plano mostra a contagem certa. → `cancelKeepsEntriesWithSettlements` (Task 5)

---

### Task 1: Banco, domínio e cálculos (V11)

**Files:**
- Create:
  - `backend/src/main/resources/db/migration/V11__recorrencias_parcelamentos.sql`;
  - em `schedule/domain/`: `RecurrenceFrequency.java`, `RecurrenceRule.java`, `RecurrenceSchedule.java`, `PlanStatus.java` (`ACTIVE`, `CANCELED`), `InstallmentPlan.java`, `Installment.java`, `InstallmentSplit.java`;
  - em `schedule/infrastructure/`: `RecurrenceRuleRepository.java`, `InstallmentPlanRepository.java`, `InstallmentRepository.java`.
- Modify: `schedule/domain/EntrySourceType.java` (`RECURRENCE`, `INSTALLMENT`), `schedule/domain/ScheduledEntry.java` (as três colunas, só leitura depois de criadas).
- Test: `schedule/RecurrenceTablesTest.java`, `schedule/RecurrenceScheduleTest.java`, `schedule/InstallmentSplitTest.java` (estes dois sem Spring).

**Interfaces:**
- Produces:
  - `RecurrenceSchedule(RecurrenceFrequency frequency, int intervalCount, LocalDate startDate, LocalDate endDate)`: `LocalDate occurrence(int k)`, `Optional<LocalDate> firstOnOrAfter(LocalDate from)` (vazio depois de `endDate`), `Optional<LocalDate> after(LocalDate date)`;
  - `RecurrenceRule.create(UUID tenantId, UUID createdBy, EntryDirection, String description, BigDecimal amount, UUID categoryId, UUID accountId, RecurrenceFrequency, int intervalCount, LocalDate startDate, LocalDate endDate)`, `update(String description, BigDecimal amount, UUID categoryId, UUID accountId, LocalDate endDate)`, `moveNext(LocalDate next)`, `end()`, `schedule()`, `isActive()` e getters (`getNextOccurrence`, `getCreatedAt`…);
  - `InstallmentSplit.fromTotal(BigDecimal total, int count, LocalDate firstDueDate)` e `fromInstallment(BigDecimal installment, int count, LocalDate firstDueDate)` → `InstallmentSplit(BigDecimal total, List<Part> parts)`, `Part(int number, BigDecimal amount, LocalDate dueDate)`; base menor que 0,01 → `IllegalArgumentException`;
  - `InstallmentPlan.create(UUID tenantId, UUID createdBy, String description, BigDecimal total, int count, LocalDate firstDueDate, UUID categoryId, UUID accountId)`, `cancel(Instant at, String reason)`; `Installment.create(UUID tenantId, UUID planId, int number, BigDecimal amount, LocalDate dueDate)`;
  - `ScheduledEntry.fromInstallment(UUID tenantId, UUID createdBy, String description, BigDecimal amount, LocalDate dueDate, UUID categoryId, UUID accountId, UUID installmentId)`, getters `getRecurrenceRuleId`, `getRecurrenceDate`, `getInstallmentId`;
  - repositórios: `RecurrenceRuleRepository.findByIdForUpdate(UUID)`, `findDueForUpdate(LocalDate until)` (ativas com `next_occurrence <= until`, por id, `PESSIMISTIC_WRITE`), `existsByCategoryId(UUID)`; `InstallmentPlanRepository.findByIdForUpdate(UUID)`, `existsByCategoryId(UUID)`; `InstallmentRepository.findByInstallmentPlanIdInOrderByNumber(Collection<UUID>)`.

- [ ] **Step 1: Testes que falham.**
  - `RecurrenceScheduleTest`: `monthlyOn31ClampsAndReturns` (31/01/2027 mensal → 28/02, 31/03, 30/04, 31/05); `yearlyOnLeapDay` (29/02/2028 anual → 28/02/2029, 29/02/2032 na ocorrência 4); `weeklyEveryTwoWeeks`; `dailyFirstOnOrAfterFarAhead` (início em 2020, `firstOnOrAfter(2026-12-08)` = 2026-12-08); `monthlyEveryTwoMonths` (05/01 → 05/03); `endDateStopsTheSchedule` (`after(última)` vazio).
  - `InstallmentSplitTest`: `centsGoToTheFirst` (1000,00 em 3 → 333,34; 333,33; 333,33; datas 31/01, 28/02, 31/03/2027); `fromInstallmentMultiplies` (150,00 × 4 → total 600,00); `singleInstallmentIsTheTotal`; `tooSmallIsRejected` (0,02 em 3).
  - `RecurrenceTablesTest` (estilo `ScheduleTablesTest`): `intervalMustBeBetween1And99`, `endBeforeStartIsRejected`, `installmentCountBetween1And480`, `appCannotUpdateNorDeleteInstallments` (42501), `appCannotDeleteRulesNorPlans` (42501), `recurrenceEntryNeedsRuleAndDate` (23514), `occurrenceIsUniquePerRule` (23505), `installmentEntryMustBeOut` (23514), `installmentHasOneEntry` (23505), `tenantSeesOnlyItsOwnRulesAndPlans`.
- [ ] **Step 2:** `./mvnw -q test -Dtest='RecurrenceTablesTest,RecurrenceScheduleTest,InstallmentSplitTest'`. Expected: FAIL (classes e tabelas não existem).
- [ ] **Step 3: Implementar** a V11, as entidades, os cálculos e os repositórios. `firstOnOrAfter` estima k pelas unidades entre o início e a data (`ChronoUnit`), recua um intervalo e avança até alcançar.
- [ ] **Step 4:** `./mvnw -q test -Dtest='RecurrenceTablesTest,RecurrenceScheduleTest,InstallmentSplitTest,ScheduleTablesTest,RlsCoverageTest'`. Expected: PASS.
- [ ] **Step 5: Commit** `feat: tabelas e cálculos de recorrências e parcelamentos`.

### Task 2: Criar, ver e listar recorrências (com a geração)

**Files:**
- Create: em `schedule/application/`: `EntryViews.java`, `RecurrenceGenerator.java`, `RecurrenceService.java`, `RecurrenceCommand.java`, `RecurrenceResponse.java`; em `schedule/api/`: `RecurrenceController.java`, `RecurrenceRequest.java`.
- Modify:
  - `EntryResponse.java` (ganha `sourceType`, `recurrenceRuleId`, `installmentPlanId`, `installmentNumber`), `ScheduleService.java` e `SettlementService.java` (respostas por `EntryViews`);
  - `ScheduleException.java` (404 e 409 das Global Constraints);
  - `ScheduledEntryRepository.java` (`insertOccurrence` nativo com `ON CONFLICT (recurrence_rule_id, recurrence_date) WHERE recurrence_rule_id IS NOT NULL DO NOTHING`, `findByRecurrenceRuleIdOrderByDueDateDesc`);
  - `ScheduleQueries.isUsed` (regras e planos também contam);
  - `application.yaml` (`app.recurrences.horizon-days: 60`, `app.recurrences.cron`), `application-test.yaml` (`cron: "-"`).
- Test: `schedule/RecurrenceApiTest.java`, `category/CategoryApiTest.java`.

**Interfaces:**
- Consumes: Task 1.
- Produces:
  - `EntryViews.of(List<ScheduledEntry>, LocalDate today)` → `List<EntryResponse>` e `one(ScheduledEntry, LocalDate today, List<EntrySettlement>)`;
  - `RecurrenceGenerator.generate(RecurrenceRule lockedRule, LocalDate today)` (`MANDATORY`) → ocorrências inseridas; `generateDueForCurrentTenant()` (`@Transactional`, usado pelo job na Task 3);
  - `RecurrenceService.list()`, `get(UUID)`, `create(UUID userId, RecurrenceCommand)`;
  - `RecurrenceResponse(UUID id, EntryDirection direction, String description, String amount, UUID categoryId, UUID accountId, RecurrenceFrequency frequency, int intervalCount, LocalDate startDate, LocalDate endDate, LocalDate nextOccurrence, boolean active, List<EntryResponse> entries)` (`entries` nulo na lista).

- [ ] **Step 1: Testes que falham** (`RecurrenceApiTest`, relógio fixo em `2026-12-08T15:00:00Z`; hoje = 08/12, horizonte = 06/02/2027):
  - `createsMonthlyRuleAndGeneratesTheHorizon`: início 05/12/2026, mensal → 201, lançamentos 05/01 e 05/02/2027 (o de 05/12 fica de fora), `nextOccurrence` 05/03/2027, `active` true; os lançamentos têm `sourceType` `RECURRENCE`, `recurrenceRuleId` e os dados da regra; auditoria `CREATE`.
  - `pastStartStartsToday`: diária com início em 2026-01-01 → o primeiro lançamento é de hoje.
  - `rejectsInvalidFieldsTogether`: sem frequência, intervalo 0, fim antes do início, categoria de receita num `OUT` → quatro erros de campo.
  - `endInThePastIsRejected`.
  - `endDateLimitsTheGeneration`: fim 20/01/2027 → só 05/01; `nextOccurrence` nulo.
  - `listsActiveFirstAndShowsEntriesOnlyInDetail`: duas regras, a lista sem `entries`, o `GET` de uma com eles.
  - `otherTenantsRuleIsNotFound`.
  - `CategoryApiTest.categoryUsedByARuleKeepsItsTypeAndIsNotDeleted`: regra com início depois do horizonte (nenhum lançamento) → mudar o tipo dá 409 e excluir dá 409.
- [ ] **Step 2:** `./mvnw -q test -Dtest='RecurrenceApiTest,CategoryApiTest'`. Expected: FAIL (404 na rota).
- [ ] **Step 3: Implementar.** Criar valida tudo num 400 (categoria e conta como em `ScheduleService`, que passa a expor os dois checks para o pacote), grava, define `next` = `firstOnOrAfter(max(início, hoje))`, gera e audita. Lista: ativas primeiro, depois `nextOccurrence` (nulos no fim) e descrição.
- [ ] **Step 4:** `./mvnw -q test -Dtest='RecurrenceApiTest,CategoryApiTest,ScheduledEntryApiTest,SettlementApiTest,ModuleBoundariesTest'`. Expected: PASS.
- [ ] **Step 5: Commit** `feat: recorrências geram os lançamentos previstos`.

### Task 3: Job diário

**Files:**
- Create: `schedule/application/RecurrenceJob.java`; `shared/config/SchedulingConfig.java` (`@EnableScheduling`).
- Modify: `tenant/application/TenantService.java` (`activeTenantIds()`), `tenant/infrastructure/TenantRepository.java`.
- Test: `schedule/RecurrenceGenerationTest.java`.

**Interfaces:**
- Consumes: `RecurrenceGenerator.generateDueForCurrentTenant()` (Task 2).
- Produces: `RecurrenceJob.run()` (`@Scheduled(cron = "${app.recurrences.cron}", zone = "America/Campo_Grande")`) → para cada id de `TenantService.activeTenantIds()`, `TenantContextHolder.runInTenant(id, …)`; exceção de um espaço vai para o log (`error`, com o id) e o laço segue.

- [ ] **Step 1: Testes que falham:**
  - `jobGeneratesWhatEntersTheHorizon`: regra criada hoje; relógio +31 dias; `job.run()` → aparece 05/03/2027, `nextOccurrence` 05/04/2027.
  - `generationIgnoresOccurrencesThatAlreadyExist`: cancela o lançamento de 05/01; volta `next_occurrence` para 05/01 por SQL no contexto do tenant; `job.run()` → nenhum lançamento novo, o de 05/01 segue cancelado (RN-22).
  - `concurrentGenerationsDoNotDuplicate`: volta `next_occurrence` como acima e roda duas gerações ao mesmo tempo (`runConcurrently` da base) → uma linha por data.
  - `generationUsesTheSpaceToday`: relógio em `2026-12-09T02:30:00Z` (22:30 de 08/12 em Campo Grande); regra diária com início 08/12 → primeira ocorrência 08/12 e a última gerada 06/02/2027.
  - `failureInOneSpaceDoesNotStopTheOthers`: o espaço A com fuso inválido gravado por SQL (se um CHECK impedir, outra falha induzida, com Ruling); `job.run()` → o espaço B gera.
- [ ] **Step 2:** `./mvnw -q test -Dtest=RecurrenceGenerationTest`. Expected: FAIL (`RecurrenceJob` não existe).
- [ ] **Step 3: Implementar.**
- [ ] **Step 4:** `./mvnw -q test -Dtest='RecurrenceGenerationTest,RecurrenceApiTest,TenantTodayTest'`. Expected: PASS.
- [ ] **Step 5: Commit** `feat: job diário de geração das recorrências`.

### Task 4: Alterar e encerrar a regra (RN-25, RN-26)

**Files:**
- Modify: `RecurrenceService.java` (`update`, `end`), `RecurrenceController.java` (`PUT /{id}`, `POST /{id}/end`), `RecurrenceRequest.java` (`applyToPending`, `cancelPendingAfterEnd`, só no PUT), `ScheduledEntryRepository.java` (pendentes da regra travados por id: `findPendingOfRuleForUpdate(UUID ruleId)`; `maxRecurrenceDate(UUID ruleId)`), `ScheduleService.java` (cancelamento e edição em lote reaproveitam a auditoria de lançamento).
- Create: `schedule/api/EndRecurrenceRequest.java`.
- Test: `schedule/RecurrenceChangeTest.java`.

**Interfaces:**
- Produces: `RecurrenceService.update(UUID id, RecurrenceCommand, boolean applyToPending, boolean cancelPendingAfterEnd)`, `end(UUID id, boolean cancelPending)`.
- Depois de alterar, `next` = primeira ocorrência depois da maior `recurrence_date` já gerada (sem nenhuma, `max(início, dia da criação no fuso do espaço)`), e a geração roda de novo.

- [ ] **Step 1: Testes que falham:**
  - `updateAffectsOnlyFutureOccurrences`: muda o valor sem a opção → os gerados ficam; o próximo gerado pelo job tem o valor novo; auditoria `UPDATE` da regra.
  - `applyToPendingChangesOnlyPendingFromToday`: um gerado quitado em parte, um pendente vencido (relógio avançado) e um pendente futuro → só o futuro muda; um `UPDATE` de `SCHEDULED_ENTRY` para ele.
  - `scheduleFieldsCannotChange`: direção, frequência, intervalo e início diferentes → 400 com os quatro campos.
  - `anticipatingTheEndCancelsOnlyPendingWhenAsked`: gerados 05/01 (quitado), 05/02 (parcial) e um pendente depois do novo fim → com `cancelPendingAfterEnd` só o pendente vira `CANCELED` com "Recorrência encerrada"; sem a opção, nada muda; `nextOccurrence` nulo.
  - `extendingTheEndGeneratesAgain`: fim 20/01/2027 → tira o fim → gera 05/02 e `next` 05/03.
  - `endStopsTheRule`: `end` com `cancelPending` → `active` false, `next` nulo, pendentes de hoje em diante cancelados, auditoria `END`; `end` de novo e `PUT` → 409 "Recorrência encerrada"; `end` sem a opção mantém os lançamentos.
- [ ] **Step 2:** `./mvnw -q test -Dtest=RecurrenceChangeTest`. Expected: FAIL (405/404).
- [ ] **Step 3: Implementar.**
- [ ] **Step 4:** `./mvnw -q test -Dtest='RecurrenceChangeTest,RecurrenceApiTest,RecurrenceGenerationTest'`. Expected: PASS.
- [ ] **Step 5: Commit** `feat: alterar e encerrar recorrências`.

### Task 5: Parcelamentos

**Files:**
- Create: em `schedule/application/`: `InstallmentService.java`, `InstallmentPlanCommand.java`, `InstallmentPlanResponse.java` (com `InstallmentView(int number, String amount, LocalDate dueDate, EntryRef entry)` e `EntryRef(UUID id, String amount, LocalDate dueDate, String status)`); em `schedule/api/`: `InstallmentPlanController.java`, `InstallmentPlanRequest.java`, `CancelPlanRequest.java`.
- Modify: `ScheduledEntryRepository.java` (lançamentos por `installment_id`, travados por id), `EntryViews.java` (já preenche `installmentPlanId` e `installmentNumber`).
- Test: `schedule/InstallmentPlanApiTest.java`, `account/AccountApiTest.java`.

**Interfaces:**
- Produces: `InstallmentService.list()`, `get(UUID)`, `create(UUID userId, InstallmentPlanCommand)`, `cancel(UUID, String reason)`; `InstallmentPlanResponse(UUID id, String description, String totalAmount, int installmentCount, LocalDate firstDueDate, UUID categoryId, UUID accountId, String status, int paidCount, LocalDate nextDueDate, String cancelReason, List<InstallmentView> installments)`.

- [ ] **Step 1: Testes que falham:**
  - `createsPlanFromTotalWithCentsOnTheFirst`: "Geladeira" 1000 em 3, primeiro vencimento 31/01/2027 → 201; lançamentos "Geladeira (1/3)" 333,34 em 31/01, "(2/3)" 333,33 em 28/02, "(3/3)" em 31/03, `sourceType` `INSTALLMENT`, `installmentPlanId`, `installmentNumber`; `status` `ACTIVE`, `paidCount` 0, `nextDueDate` 31/01; auditoria `CREATE`.
  - `createsPlanFromInstallmentAmount`: 150 × 4 → `totalAmount` 600,00.
  - `rejectsInvalidPlan`: os dois valores, nenhum, 0 e 481 parcelas, categoria de receita, 0,02 em 3 → os textos das Global Constraints.
  - `renegotiatedInstallmentShowsBothValues`: editar o lançamento 2 (valor e vencimento) → o plano mostra o contratado e o vigente; quitar todos → `FINISHED`, `paidCount` 3, `nextDueDate` nulo.
  - `cancelKeepsEntriesWithSettlements`: 1 quitada, 2 parcial, 3 pendente → cancelar com "Comprei à vista" → 3 vira `CANCELED` com "Parcelamento cancelado: Comprei à vista", 1 e 2 ficam; plano `CANCELED`; cancelar de novo → 409; auditoria `CANCEL` no plano e no lançamento 3.
  - `otherTenantsPlanIsNotFound`.
  - `AccountApiTest.accountUsedByAPlanCannotBeDeleted`.
- [ ] **Step 2:** `./mvnw -q test -Dtest='InstallmentPlanApiTest,AccountApiTest'`. Expected: FAIL.
- [ ] **Step 3: Implementar.** Criar grava plano, parcelas (com `flush`) e lançamentos na mesma transação. Lista: mais recentes primeiro.
- [ ] **Step 4:** `./mvnw -q verify > ../.superpowers/sdd/<plano>/verify.log`. Expected: todos os testes PASS.
- [ ] **Step 5: Commit** `feat: parcelamentos de boleto e carnê`.

### Task 6: Frontend — tipos, APIs, cálculos, navegação e origem do lançamento

**Files:**
- Create: `services/recurrenceApi.ts`, `services/installmentApi.ts`, `modules/schedule/recurrenceSchedule.ts` (+ teste), `modules/schedule/installmentSplit.ts` (+ teste), `modules/schedule/ScheduleNav.tsx`, `modules/schedule/EntryOrigin.tsx`.
- Modify: `services/types.ts`, `services/dates.ts` (`addDays`, `addMonths`, `addYears`, com teste), `scheduleFixtures.ts` (os campos novos), `ScheduledEntriesPage.tsx` (navegação e ícone `Repeat`), `ScheduledEntryFormPage.tsx` (origem).
- Test: `recurrenceSchedule.test.ts`, `installmentSplit.test.ts`, `dates.test.ts`, `ScheduledEntriesPage.test.tsx`, `ScheduledEntryFormPage.test.tsx`.

**Interfaces:**
- Produces:
  - `occurrences(rule: { frequency, intervalCount, startDate, endDate }, from: string, count: number): string[]`;
  - `describeSchedule(frequency, intervalCount, startDate): string` (frases das Global Constraints);
  - `splitInstallments(mode: 'total' | 'installment', amount: string, count: number, firstDueDate: string): { total: string; parts: { number: number; amount: string; dueDate: string }[] } | null` (em centavos; nulo se a parcela ficar abaixo de 1 centavo);
  - `createRecurrenceApi(client)`: `list`, `get`, `create`, `update`, `end`; `createInstallmentApi(client)`: `list`, `get`, `create`, `cancel`.

- [ ] **Step 1: Testes que falham:** as mesmas datas de `RecurrenceScheduleTest` e `InstallmentSplitTest` (31/01 mensal; 29/02 anual; 1000 em 3); as frases ("Todo mês, dia 5", "A cada 2 semanas, às terças", "Todo mês, dia 31 ou o último do mês", "Todo ano, em 29 de fevereiro"); a lista mostra a navegação com "Lançamentos" marcado (`aria-current="page"`) e o ícone "Recorrente"; o lançamento gerado mostra "Gerado pela recorrência Internet" com link para `/previstos/recorrencias/r1`, e a parcela "Parcela 2 de 3 de Geladeira" com link para o plano.
- [ ] **Step 2:** `npm test -- --run`. Expected: FAIL nos novos.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4:** `npm test -- --run && npm run lint && npm run build`. Expected: PASS, sem avisos.
- [ ] **Step 5: Commit** `feat(frontend): base das recorrências e parcelamentos`.

### Task 7: Frontend — recorrências

**Files:**
- Create: `modules/schedule/RecurrencesPage.tsx`, `RecurrenceFormPage.tsx`, `recurrenceFixtures.ts` e os testes.
- Modify: `App.tsx` (rotas), `Schedule.module.css`.

Esboço (360 px; no desktop, a mesma coluna com largura máxima, e o formulário em `ui.narrow`):

```
A pagar e receber        [Nova recorrência]
Lançamentos · Recorrências · Parcelamentos
┌──────────────────────────────────────────┐
│ (ícone) Internet              R$ 120,00  │
│ Todo mês, dia 5               A pagar    │
│ Próxima: 05/01/2027                      │
├──────────────────────────────────────────┤
│ (ícone) Salário             R$ 5.000,00  │
│ Todo mês, dia 5               A receber  │
└──────────────────────────────────────────┘
▸ Encerradas (1)

Nova recorrência
[A pagar | A receber]
Descrição / Valor / Categoria / Conta prevista
Frequência [Mensal ▾]   A cada [1] mês
Início [08/12/2026]     Fim (opcional) [  ]
┌ Todo mês, dia 8 ─────────────────────────┐
│ Próximas: 08/12/2026, 08/01/2027, 08/02… │
└──────────────────────────────────────────┘
[Salvar]
```

- [ ] **Step 1: Testes que falham:** a lista separa ativas e "Encerradas (1)" e mostra frase e próxima; o formulário novo envia o corpo certo (direção pela URL, `intervalCount` número, fim nulo), mostra a prévia e o aviso de início no passado; o de edição mostra a agenda só para leitura, envia as opções, lista os lançamentos gerados com link e encerra com a opção marcada; uma regra encerrada abre só para leitura; erro de campo do servidor aparece no campo.
- [ ] **Step 2:** `npm test -- --run src/modules/schedule`. Expected: FAIL.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4:** `npm test -- --run && npm run lint && npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): telas de recorrências`.

### Task 8: Frontend — parcelamentos

**Files:**
- Create: `modules/schedule/InstallmentPlansPage.tsx`, `InstallmentPlanFormPage.tsx`, `InstallmentPlanPage.tsx`, `installmentFixtures.ts` e os testes.
- Modify: `App.tsx`, `Schedule.module.css`.

Esboço (360 px; no desktop a tabela ganha colunas, no celular cada parcela é uma linha de duas alturas):

```
Novo parcelamento
Descrição [Geladeira]
Informar (•) Valor total ( ) Valor da parcela
Valor [1.000,00]   Parcelas [3]
Primeiro vencimento [31/01/2027]
Categoria / Conta prevista
Prévia das parcelas
 1  31/01/2027  R$ 333,34
 2  28/02/2027  R$ 333,33
 3  31/03/2027  R$ 333,33
[Criar parcelamento]

Geladeira                         Ativo
R$ 1.000,00 em 3x · 1 de 3 quitadas
Parcela  Vencimento         Valor              Situação
2        05/03 (era 28/02)  R$ 310,00 (era …)  Pendente
```

- [ ] **Step 1: Testes que falham:** a lista mostra "k de N quitadas", próximo vencimento e as etiquetas; o formulário troca entre total e parcela, mostra a prévia (1000 em 3 com 333,34 na 1ª; acima de 12, "e mais N parcelas até …"), envia só um dos valores e vai para o detalhe; o detalhe mostra "(era …)" quando o vigente mudou, linka cada lançamento e cancela com motivo; cancelado mostra o motivo e não tem o botão.
- [ ] **Step 2:** `npm test -- --run src/modules/schedule`. Expected: FAIL.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4:** `npm test -- --run && npm run lint && npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(frontend): telas de parcelamentos`.
