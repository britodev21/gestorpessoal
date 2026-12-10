# Fase 17: período em "A pagar e receber" (plano de implementação)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a lista "Em aberto" de `/previstos` passa a mostrar só o que vence nos próximos 7 ou 30 dias (padrão 30) ou tudo. Os atrasados aparecem sempre.

**Architecture:** só no frontend. O backend já filtra o vencimento por `to`, inclusive, e calcula os totais com o mesmo filtro. A página lê o período da URL (`periodo`) e manda `to = hoje + N dias`, sem `from`, para não cortar os atrasados.

**Tech Stack:** React 19, React Router, Vitest e Testing Library, CSS Modules.

**Spec:** `docs/architecture.md` §10.20 e decisão 153 (aprovado pelo usuário em 2026-12-10).

## Global Constraints

- Opções exatas: "7 dias", "30 dias" (padrão) e "Tudo". Na URL, `periodo` ausente = 30, `periodo=7` e `periodo=tudo`.
- "Hoje" é o dia no fuso do espaço (`todayIn(activeTenant?.timezone)`), não o do navegador.
- O período vale só na situação "Em aberto". Em "Atrasados" e "Quitados" o controle some e não vai `to`.
- Lista vazia com 7 ou 30 dias mostra "Nada vence nos próximos N dias." e o botão "Ver tudo". Com "Tudo", o texto continua "Nada por aqui."
- Sem dependências novas. Nada muda no backend nem nos endpoints.

## Review Focus

1. Atrasado com vencimento antigo continua na lista em qualquer período, porque não vai `from`.
2. URL `?situacao=quitados&periodo=7`: o período não pode cortar os quitados, então não vai `to`.
3. O dia vem do fuso do espaço (Campo Grande). Perto da meia-noite, o do navegador daria um dia a mais ou a menos.
4. `periodo` com valor desconhecido na URL volta para 30 dias.
5. A seleção para quitar feita em "30 dias" é limpa ao trocar para "7 dias", porque esconderia itens selecionados (a identidade de `filters` já recomeça a seleção).

---

### Task 1: período na lista e na URL

**Files:**
- Modify: `frontend/src/services/types.ts` (`EntryFilters` ganha `to?: string`)
- Modify: `frontend/src/services/scheduleApi.ts` (`queryOf` manda `to`, depois de `situation`)
- Modify: `frontend/src/modules/schedule/scheduleLabels.ts` (`PERIODS` e `periodFromQuery`)
- Modify: `frontend/src/modules/schedule/ScheduledEntriesPage.tsx`
- Modify: `frontend/src/modules/schedule/Schedule.module.css` (grupo de pílulas pequenas)
- Modify: `docs/architecture.md` (§10.20 e decisão 153)
- Test: `frontend/src/modules/schedule/ScheduledEntriesPage.test.tsx`

**Interfaces:**
- Produces: `type EntryPeriod = 7 | 30 | null`. O valor `null` é "Tudo".
- Produces: `PERIODS: { period: EntryPeriod; label: string; query: string }[]`, na ordem 7 (`'7'`), 30 (`''`), Tudo (`'tudo'`).
- Produces: `periodFromQuery(value: string | null): EntryPeriod`.

- [ ] **Step 1: testes que falham, em `describe('período')`**
  - `lists what is due in the next 30 days by default, with the overdue ones`: o botão "30 dias" tem `aria-pressed="true"`, o pedido tem `to = addDays(todayInCampoGrande(), 30)` e não tem `from`.
  - `switches to 7 days and to everything`: clicar em "7 dias" faz o último pedido ter `to = hoje + 7`. Clicar em "Tudo" faz o último pedido não ter `to`.
  - `has no period on overdue or paid`: `/previstos?situacao=quitados&periodo=7` faz um pedido sem `to` e não mostra o grupo "Período".
  - `falls back to 30 days on an unknown period`: `/previstos?periodo=99` faz um pedido com `to = hoje + 30`.
  - `says nothing is due in the period and offers to see everything`: com a lista vazia aparece "Nada vence nos próximos 30 dias.", e clicar em "Ver tudo" faz um pedido sem `to`.
  - `clears the selection when the period changes`: marcar "Selecionar Aluguel" e clicar em "7 dias" faz sumir o link "Pagar selecionados".
  - O teste `lista vazia` passa a abrir `/previstos?periodo=tudo` e continua esperando "Nada por aqui.".
- [ ] **Step 2: rodar `npx vitest run src/modules/schedule/ScheduledEntriesPage.test.tsx`.** Esperado: os testes novos falham.
- [ ] **Step 3: implementar.** O grupo é `role="group"` com `aria-label="Período"`, com botões `aria-pressed`, ao lado do select "Situação". O `filters` inclui `to` quando a situação é OPEN e o período não é nulo.
- [ ] **Step 4: rodar os testes da página e a suíte inteira (`npx vitest run`), mais `npx tsc -b` e `npm run lint`.** Esperado: tudo verde; o lint só com os 2 avisos que já existiam.
- [ ] **Step 5: commit, PR, CI verde, merge e deploy**, como nas outras fases.
