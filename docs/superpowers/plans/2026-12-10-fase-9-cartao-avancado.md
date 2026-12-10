# Fase 9 — Cartão avançado: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Estorno de compra, encargo numa fatura escolhida, saldo levado para a fatura seguinte (rotativo, com juros e IOF) e resumo da fatura por categoria.

**Architecture:**
- **Estorno:** é a movimentação nova `REFUND`, criada pelo módulo de movimentações, que avisa o cartão por `CardPurchases.refunded`.
- **Encargo e saldo levado:** nascem no cartão (`InvoiceActions`). O encargo cria a despesa por `TransactionService.createCardCharge`, sem a regra da data. O saldo levado não é movimentação: é o par de itens `CARRYOVER`.
- **Itens da fatura:** ganham `item_kind`. O total conta o `CARRYOVER` sempre e os outros enquanto a movimentação não for cancelada.

**Tech Stack:** Java 21, Spring Boot 4.2, Flyway (V14), React 19.

**Spec:** `docs/architecture.md` §10.12 e decisões 120–124; `docs/business-rules.md` RN-110 a RN-116; `docs/database.md` §3.8.

## Global Constraints

- Mensagens em pt-BR, exatamente as dos testes.
- Datas pelo fuso do tenant.
- Nada no `main` sem a revisão do usuário.

## Tarefas

1. V14: `REFUND` e `refunded_transaction_id`; `item_kind`, `related_invoice_id` e os sinais dos itens. Teste: `CardAdvancedTablesTest`.
2. Estorno de ponta a ponta. Teste: `CardRefundTest`.
3. Encargo, saldo levado e resumo por categoria. Teste: `CardInvoiceActionsTest`.
4. Frontend: fatura (tipos, crédito, por categoria, ações); telas de encargo, levar saldo e estornar; lista e formulário com o estorno. Testes: `InvoicePage`, `InvoiceActionPages`, `RefundPage`, `TransactionsPage` e `TransactionFormPage`.
5. Revisão visual em 360 e 1280 px, claro e escuro; documentação; PR.

---

## Registro da execução (2026-12-10)

- **Task 1:** testes da V14 vermelhos (colunas inexistentes), depois verdes. Commits `342060b` e `9cb137a`.
- **Task 2:** 7 testes de estorno vermelhos, depois verdes. Commit `28148c1`.
  - O CI pegou `CardTablesTest.invoiceMonthIsFirstDayAndUniquePerCard`, que exigia total ≥ 0. A regra mudou de propósito (decisão 121), e o teste foi ajustado.
- **Task 3:** 5 testes vermelhos, depois verdes. Commit `7339ea0`.
  - Uma falha de rede no CI (download do Maven) foi repetida, e a suíte passou inteira.
- **Task 4:** testes do frontend vermelhos, depois verdes. Commit `a857736`.
- **Revisão visual:**
  - no celular, as barras do "Por categoria" ficavam minúsculas e passaram para baixo do nome;
  - no desktop, a coluna do valor ficou fixa, para as barras alinharem;
  - o campo desabilitado ganhou aparência de travado (valia para a compra no cartão e para a importada também);
  - o "Estornar" virou botão;
  - a explicação do "Levar o saldo" entrou no formulário.

**Rulings**

- **Ruling: a fatura pode ficar com crédito (total negativo).** O plano original levava o excesso do estorno sozinho para a fatura seguinte, "até zerar". Sem compras futuras, isso entraria em cadeia sem fim. O crédito fica na fatura, e o usuário leva para a seguinte pelo "Levar o saldo". Custo se errado: o crédito não desconta sozinho da próxima fatura; a pessoa precisa tocar no botão.
- **Ruling: o estorno vai para a primeira fatura sem nenhum pagamento a partir da data.** Uma fatura paga em parte ficaria com total abaixo do pago. Custo se errado: o estorno pode cair um mês depois do que o banco mostra.
- **Ruling: o saldo levado nunca tem movimentação.** A V14 chegou a permitir `transaction_id` no `CARRYOVER`, para o crédito de um estorno sumir junto com ele. O desenho do crédito deixou isso sem uso, e a restrição ficou `(CARRYOVER) = (transaction_id IS NULL)`. Custo se errado: nenhum, porque a V14 ainda não estava no `main`.
- **Ruling: o encargo pode ser estornado**, porque é uma despesa no cartão como a compra. Custo se errado: nenhum (estornar anuidade é comum).
- **Ruling: juros e IOF vão para "Impostos e taxas"** ou, se ela estiver arquivada, para "Outras despesas". Custo se errado: a pessoa troca a categoria do encargo depois.
