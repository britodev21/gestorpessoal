# Regras de negócio — Gestor Pessoal

> Cada regra tem um identificador (`RN-xx`). Planos de implementação, testes e commits devem citar o identificador da regra que implementam. Uma regra só muda aqui primeiro.

Status: **proposta para aprovação** — 2026-12-06

---

## Glossário

| Termo | Significado | Tabela |
|---|---|---|
| Espaço financeiro (tenant) | Unidade de isolamento dos dados. Hoje, um por usuário; no futuro, compartilhável | `tenants` |
| Conta financeira | Onde o dinheiro está ou onde a dívida se acumula: banco, carteira, dinheiro, cartão | `financial_accounts` |
| Movimentação | Dinheiro que efetivamente entrou, saiu ou mudou de conta | `transactions` |
| Obrigação / conta a pagar | Compromisso com vencimento. Não movimenta saldo até ser paga | `payables` |
| Pagamento | Movimentação que quita uma ou mais obrigações | `transactions` + `payment_allocations` |
| Alocação | Quanto de um pagamento foi para cada obrigação | `payment_allocations` |
| Recorrência | Regra que gera obrigações periodicamente | `recurrence_rules` |
| Parcelamento | Compromisso dividido em parcelas, cada uma com sua obrigação | `installment_plans`, `installments` |
| Hoje | A data atual no fuso do tenant (`tenants.timezone`, padrão `America/Sao_Paulo`) | — |

## Enums

| Enum | Valores |
|---|---|
| Status do usuário | `ACTIVE`, `BLOCKED` |
| Status do tenant | `ACTIVE`, `SUSPENDED`, `CLOSED` |
| Papel no tenant | `OWNER` (MVP), `ADMIN`, `MEMBER` (futuro) |
| Status do vínculo | `ACTIVE`, `REMOVED` |
| Tipo de conta | `BANK`, `WALLET`, `CASH`, `CREDIT_CARD` (fase de cartões) |
| Tipo de categoria | `INCOME`, `EXPENSE` |
| Tipo de movimentação | `INCOME`, `EXPENSE`, `TRANSFER` |
| Status da movimentação | `POSTED`, `CANCELED` |
| Meio de pagamento | `PIX`, `BOLETO`, `DEBIT_CARD`, `CREDIT_CARD`, `CASH`, `BANK_TRANSFER`, `AUTO_DEBIT`, `OTHER` |
| Origem da obrigação | `MANUAL`, `RECURRENCE`, `INSTALLMENT`, `INVOICE` (fase de cartões) |
| Status gravado da obrigação | `PENDING`, `PARTIALLY_PAID`, `PAID`, `CANCELED` |
| Status efetivo da obrigação (API) | os anteriores + `OVERDUE` |
| Frequência | `DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY` |
| Origem do parcelamento | `MANUAL` (MVP), `CREDIT_CARD`, `LOAN` |
| Status do lote de importação | `PROCESSING`, `READY`, `CONFIRMED`, `CANCELED`, `FAILED` |
| Status da linha importada | `VALID`, `INVALID`, `DUPLICATE`, `IGNORED`, `IMPORTED` |
| Direção da linha importada | `IN`, `OUT` |
| Tipo da linha importada | `INCOME`, `EXPENSE`, `TRANSFER`, `PAYMENT` |

---

## Acesso e multitenancy

- **RN-60** — Todo cadastro cria, na mesma transação de banco: o usuário, um tenant chamado "Finanças de {primeiro nome}", o vínculo `OWNER` e a cópia de `default_categories` para `categories` do novo tenant.
- **RN-61** — Um usuário só acessa um tenant com vínculo `ACTIVE` em `tenant_members` e tenant `ACTIVE`. O tenant ativo vem do header `X-Tenant-Id` e é validado em toda requisição; caso contrário, 403.
- **RN-62** — Todo registro referenciado por outro pertence ao mesmo tenant (FK composta + RLS). Um id de outro tenant se comporta como inexistente (404), nunca como "sem permissão", para não revelar que existe.
- **RN-63** — O e-mail é único na plataforma, sem diferenciar maiúsculas e minúsculas (gravado em minúsculas).

## Contas e categorias

- **RN-01** — Uma conta só pode ser excluída enquanto nada a referencia (movimentações, obrigações, regras, importações). Depois disso, só pode ser arquivada (`is_active = false`), e **só com saldo atual zero**, para que o dinheiro não suma dos totais. Conta arquivada não aparece nas listas de seleção, não recebe movimentações novas e continua nos relatórios e no histórico. Pode ser reativada.
- **RN-02** — Categorias seguem a mesma regra de exclusão e arquivamento. O tipo (`INCOME`/`EXPENSE`) de uma categoria em uso não pode ser alterado.

## Movimentações

- **RN-03** — **Saldo da conta.** O usuário informa o saldo inicial e a data a que ele se refere (`initial_balance_date`, padrão: o dia da criação da conta). O saldo informado é o do **início** daquele dia.
  - Efeito de cada movimentação `POSTED`: `INCOME` soma na conta; `EXPENSE` subtrai; `TRANSFER` subtrai da origem e soma no destino.
  - **Saldo atual** = saldo inicial + efeitos das movimentações com data ≥ `initial_balance_date`.
  - Movimentações anteriores a `initial_balance_date` são **histórico**: já estão contidas no saldo informado e não alteram o saldo atual. Servem para relatórios e para calcular o saldo em datas passadas.
  - Assim, quem informa "hoje tenho R$ 2.000" e depois importa os 3 meses anteriores continua com o saldo atual correto.
  - Alterar o saldo inicial ou a data dele é permitido e auditado (RN-70).
  - O saldo nunca é gravado; é sempre calculado.
- **RN-04** — Valores são sempre positivos. A direção vem do tipo.
- **RN-05** — Transferência não é receita nem despesa: não tem categoria e não entra em relatórios de receitas/despesas. Origem e destino devem ser contas diferentes do mesmo tenant.
- **RN-06** — `INCOME` e `EXPENSE` **sem alocações** exigem categoria do mesmo tipo (receita → categoria `INCOME`, despesa → categoria `EXPENSE`). Transações **com alocações** (pagamentos de contas) não têm categoria própria (`category_id` nulo); a categoria vem de cada obrigação quitada (RN-17).
- **RN-07** — `transaction_date` não pode ser posterior a hoje. O que está no futuro é obrigação ou recorrência.
- **RN-08** — **Cancelamento**: a movimentação não é apagada. Recebe `status = CANCELED`, data, autor e motivo (obrigatório). Sai do saldo e dos relatórios e continua visível no histórico com o filtro "mostrar canceladas". Cancelamento não pode ser desfeito; para corrigir, cria-se uma nova movimentação.
- **RN-09** — **Edição**:

  | Situação | Pode editar | Não pode editar |
  |---|---|---|
  | Movimentação comum (sem alocações, não importada) | tudo: descrição, observações, categoria, meio de pagamento, valor, data, tipo, conta e destino | — |
  | Movimentação importada (`import_fingerprint` preenchido) | descrição, observações, categoria, meio de pagamento | valor, data, tipo e conta, que identificam a linha do extrato (RN-54) |
  | Pagamento (com alocações) | descrição, observações, data, meio de pagamento | valor, conta, tipo (não tem categoria, RN-06) |
  | Cancelada | nada | — |

  O que não pode ser editado se corrige cancelando e lançando de novo. Toda edição é auditada com valores antes/depois (RN-70).

## Contas a pagar

- **RN-10** — Cadastrar uma obrigação não altera nenhum saldo. Dinheiro só sai quando o pagamento é registrado.
- **RN-11** — **Status gravado**, recalculado na mesma transação de banco sempre que um pagamento é registrado ou cancelado:
  - valor pago = Σ `amount` das alocações cujas transações estão `POSTED`;
  - pago = 0 → `PENDING`; 0 < pago < valor → `PARTIALLY_PAID`; pago = valor → `PAID`;
  - `CANCELED` só muda por ação do usuário (RN-13).
- **RN-12** — **Atraso é calculado, não gravado.** Status efetivo devolvido pela API: `OVERDUE` quando o status gravado é `PENDING` ou `PARTIALLY_PAID` e `due_date` < hoje; caso contrário, o próprio status gravado.
- **RN-13** — **Cancelar obrigação**: exige motivo. Se houver pagamentos ativos, eles continuam valendo e o saldo restante é encerrado (perdão, renegociação). Obrigação `PAID` não pode ser cancelada; cancela-se o pagamento antes.
- **RN-14** — **Editar obrigação**: permitido enquanto não estiver `PAID` nem `CANCELED`. O valor não pode ficar abaixo do que já foi pago. Se o novo valor for igual ao pago, o status passa a `PAID`.
- **RN-15** — **Registrar pagamento** é uma operação atômica: cria a transação, cria as alocações e recalcula o status das obrigações envolvidas. Ou tudo acontece, ou nada. Regras:
  - As obrigações envolvidas são travadas (`SELECT ... FOR UPDATE`) antes do cálculo, para evitar dois pagamentos simultâneos ultrapassarem o valor devido.
  - Só obrigações `PENDING` ou `PARTIALLY_PAID` podem receber pagamento.
  - Para cada obrigação: Σ `amount` das alocações ativas ≤ valor da obrigação.
  - `interest_amount` ≥ 0; 0 ≤ `discount_amount` < `amount` (desconto de 100% é cancelamento, RN-13).
  - Valor da transação = Σ (`amount` + `interest_amount` − `discount_amount`) das suas alocações. Pagamento com alocações é sempre totalmente alocado.
  - O tipo da transação é `EXPENSE` para obrigações comuns. Para obrigação de fatura (`INVOICE`, fase de cartões), é `TRANSFER` da conta pagadora para a conta do cartão, com uma única alocação.
  - Uma mesma transação não mistura obrigações comuns e de fatura.
  - A conta sugerida para o pagamento é a `financial_account_id` da obrigação, se houver.
- **RN-16** — **Cancelar pagamento** = cancelar a transação (RN-08). As alocações permanecem gravadas, mas deixam de contar, e o status de cada obrigação afetada é recalculado na mesma transação de banco.
- **RN-17** — **Relatórios por categoria** usam o valor em dinheiro, na data da transação:
  - transação sem alocações → valor total na categoria da transação;
  - transação com alocações → para cada alocação, `amount + interest_amount − discount_amount` na categoria da obrigação.

  Juros pagos e descontos obtidos também podem ser totalizados à parte.
- **RN-18** — Obrigações usam apenas categorias do tipo `EXPENSE`.

## Recorrências

- **RN-20** — A recorrência gera obrigações com `source_type = RECURRENCE` para cada ocorrência com data ≤ hoje + **60 dias** (horizonte configurável). Cada obrigação gerada copia descrição, valor, categoria e conta prevista da regra, com `due_date = recurrence_date`. `start_date` pode estar no passado, mas só define o dia de referência: ocorrências anteriores ao dia em que a regra foi criada **não** são geradas (ninguém quer 24 contas de internet vencidas). A obrigação do mês corrente que já passou, se existir, é lançada manualmente.
- **RN-21** — Cálculo das datas a partir de `start_date`, a cada `interval_count` unidades de `frequency`:
  - `DAILY`/`WEEKLY`: soma de dias/semanas.
  - `MONTHLY`: mesmo dia de `start_date`; se o mês não tiver esse dia, usa o último dia do mês (dia 31 → 30/04, 28 ou 29/02). O mês seguinte volta ao dia original.
  - `YEARLY`: mesmo dia e mês; 29/02 vira 28/02 em anos não bissextos.
  - Nenhuma ocorrência depois de `end_date`.
- **RN-22** — A geração é **idempotente**: a unicidade `(recurrence_rule_id, recurrence_date)` impede duplicar uma ocorrência, inclusive em execuções simultâneas (inserção que ignora conflito). Ocorrência cancelada pelo usuário não é gerada de novo.
- **RN-23** — `next_occurrence` avança após cada geração e fica nula quando a regra termina.
- **RN-24** — A geração roda: (a) ao criar ou alterar uma regra; (b) em um job diário às 03:00 (`America/Sao_Paulo`). O job percorre os tenants ativos, cada um em sua própria transação com o contexto do tenant definido. A falha em um tenant não interrompe os outros e é registrada no log.
- **RN-25** — **Alterar a regra.** Podem mudar: descrição, valor, categoria, conta prevista e `end_date`. **Não** podem mudar: `frequency`, `interval_count` e `start_date`; para mudar a agenda, encerra-se a regra e cria-se outra (a interface pode fazer os dois passos de uma vez). A alteração afeta as ocorrências ainda não geradas; o usuário pode optar por aplicá-la também às obrigações já geradas que estejam `PENDING`, sem pagamentos e com vencimento a partir de hoje.
- **RN-26** — **Desativar a regra ou antecipar `end_date`** interrompe a geração e recalcula `next_occurrence`. O usuário escolhe se as obrigações já geradas, `PENDING`, sem pagamentos e fora da nova vigência são canceladas (motivo: "Recorrência encerrada") ou mantidas.
- **RN-27** — O usuário pode alterar o vencimento de uma ocorrência gerada (por exemplo, para o próximo dia útil) sem afetar a regra nem a unicidade. Ajuste automático para dias úteis e feriados fica fora do MVP.

## Parcelamentos

- **RN-30** — Criar um parcelamento `MANUAL` (boleto, carnê) gera, numa única transação de banco, o plano, as N parcelas e N obrigações (`source_type = INSTALLMENT`), uma por parcela. As parcelas (`installments`) são o **cronograma original** e nunca mudam. O valor e o vencimento **vigentes** ficam na obrigação, que pode ser editada pelas regras normais (RN-14, RN-27). A tela do parcelamento mostra os dois quando divergirem.
- **RN-31** — O usuário informa o valor total ou o valor de cada parcela (total = parcela × N).
- **RN-32** — **Arredondamento**: parcela base = total ÷ N truncado em 2 casas; os centavos restantes vão para a 1ª parcela. Ex.: R$ 1.000,00 em 3x → 333,34 + 333,33 + 333,33.
- **RN-33** — Vencimentos mensais a partir de `first_due_date`, com a regra de fim de mês da RN-21.
- **RN-34** — Descrição de cada obrigação: `"{descrição do plano} ({k}/{N})"`.
- **RN-35** — Cancelar o parcelamento exige motivo (`cancel_reason`) e cancela as obrigações ainda sem pagamento, com o motivo "Parcelamento cancelado: {motivo}". As pagas ou parcialmente pagas permanecem como estão.
- **RN-36** — No parcelamento `MANUAL`, a despesa é reconhecida a cada parcela paga (cada pagamento é uma `EXPENSE`), e não na criação do plano.

## Dashboard e agenda (detalhes definidos no início da fase 5)

- **RN-40** — O dashboard mostra pelo menos: saldo total das contas ativas, receitas e despesas do mês, obrigações vencidas, obrigações a vencer nos próximos 7 e 30 dias, despesas por categoria no mês e fluxo mensal (receitas × despesas) dos últimos 6 meses.
- **RN-41** — A agenda mostra as obrigações por data de vencimento num calendário mensal, com status efetivo, e permite registrar o pagamento a partir dela.
- **RN-42** — **Saldo projetado** até a data D = saldo atual das contas ativas − Σ saldo devedor das obrigações abertas com vencimento ≤ D.

## Importação

- **RN-50** — Fluxo: envio do arquivo → leitura → linhas em `import_rows` → revisão pelo usuário → confirmação → criação das transações. **Nada é gravado em `transactions` antes da confirmação.**
- **RN-51** — Formatos: CSV (separador `;` ou `,`, codificação UTF-8 ou ISO-8859-1) e XLSX. Limite de 5 MB e 5.000 linhas por arquivo. Cada importação é feita para uma conta escolhida pelo usuário. O usuário mapeia as colunas: data, descrição e valor (único com sinal, ou colunas separadas de débito e crédito).
- **RN-52** — Validação por linha: data válida e não futura; valor numérico (aceita formato brasileiro `1.234,56`) e diferente de zero; descrição não vazia. Valor negativo ou de débito → direção `OUT`; positivo ou de crédito → `IN`. Linhas com erro ficam `INVALID`, com as mensagens em `errors`.
- **RN-52a** — **Tipo de cada linha** (`row_type`), sugerido pela direção e ajustável na revisão:

  | Tipo | Direção | O usuário informa | Ao confirmar, cria |
  |---|---|---|---|
  | `INCOME` | IN | categoria de receita | transação `INCOME` |
  | `EXPENSE` | OUT | categoria de despesa | transação `EXPENSE` |
  | `TRANSFER` | IN ou OUT | a outra conta própria | transação `TRANSFER` (OUT: esta conta → outra; IN: outra → esta) |
  | `PAYMENT` | OUT | a conta a pagar quitada | pagamento (RN-15) com uma alocação: principal = menor valor entre a linha e o saldo devedor; o que exceder vira `interest_amount` |

  Uma linha `PAYMENT` só aponta para obrigações `PENDING`/`PARTIALLY_PAID`. A revisão sugere obrigações abertas com valor igual e vencimento próximo da data da linha.
- **RN-53** — **Idempotência do arquivo**: o mesmo arquivo (mesmo SHA-256) para a mesma conta é recusado enquanto existir lote `PROCESSING`, `READY` ou `CONFIRMED` dele.
- **RN-54** — **Idempotência da linha**: `fingerprint` = SHA-256 de `conta do extrato | data | valor | direção | descrição normalizada | ordem da ocorrência`, em que a ordem conta quantas linhas idênticas apareceram antes no mesmo arquivo (dois cafés iguais no mesmo dia geram fingerprints diferentes). Linha cujo fingerprint já existe em `transactions` do tenant fica `DUPLICATE` e não é importada. A descrição normalizada é a descrição sem espaços extras, em minúsculas e sem acentos. O fingerprint usa a direção (e não o tipo escolhido na revisão) para não mudar quando o usuário reclassifica a linha.
- **RN-55** — Linhas que coincidem em data e valor com uma transação já existente que movimente a mesma conta (lançada manualmente, um pagamento registrado pelo app ou uma transferência vinda de outra conta, inclusive a importada pelo extrato da outra conta) são sinalizadas como **possível duplicata** na revisão. Não são bloqueadas, e a sugestão padrão é ignorá-las.
- **RN-56** — Na revisão o usuário pode ajustar tipo, categoria, conta de contrapartida, obrigação e descrição, ignorar linhas (`IGNORED`) e cancelar o lote. Uma linha só pode ser confirmada com as informações exigidas pelo seu tipo (RN-52a).
- **RN-57** — A confirmação cria, numa única transação de banco, o que cada linha `VALID` não ignorada exige (RN-52a), grava o `import_fingerprint` na transação, marca a linha como `IMPORTED` com o `transaction_id` e o lote como `CONFIRMED`.
- **RN-58** — O arquivo enviado não é guardado depois de lido; ficam apenas as linhas em `import_rows`.
- **RN-59** — Transações importadas podem ser canceladas e ter descrição, observações, categoria e meio de pagamento editados. Valor, data, tipo e conta **não** mudam, porque formam o fingerprint (RN-09). Uma transação importada e depois cancelada mantém o fingerprint: reimportar o mesmo extrato não a traz de volta.

## Auditoria

- **RN-70** — Geram registro em `audit_logs`, na mesma transação de banco da operação: criação, edição e cancelamento de movimentações e obrigações; registro e cancelamento de pagamentos; criação, alteração e desativação de recorrências e parcelamentos; alteração de saldo inicial ou da data dele; exclusão, arquivamento e reativação de contas e categorias; confirmação de importação. Edições guardam os valores antes e depois.

## Datas e valores

- **RN-80** — "Hoje", "vencido" e "mês atual" são sempre calculados no fuso do tenant.
- **RN-81** — Cálculos monetários usam `BigDecimal` com escala 2. Arredondamento `HALF_UP`, exceto na divisão de parcelas (RN-32).

---

## Pós-MVP (regras previstas, revistas no início de cada fase)

### Cartões de crédito

- **RN-90** — O cartão é uma conta `CREDIT_CARD` com um registro em `credit_cards` (1:1).
- **RN-91** — A compra é uma `EXPENSE` na conta do cartão, na data da compra, pelo valor **total**, mesmo se parcelada. O saldo do cartão fica negativo (dívida). Limite disponível = limite + saldo da conta do cartão.
- **RN-92** — A compra vai para a fatura cujo fechamento é posterior à data da compra. Compras feitas no dia do fechamento vão para a fatura seguinte (a validar na fase).
- **RN-93** — Compra parcelada: plano `CREDIT_CARD` + parcelas + um `invoice_item` por parcela em faturas sucessivas. Parcelas de cartão **não** geram obrigações.
- **RN-94** — Cada fatura tem uma obrigação (`source_type = INVOICE`, sem categoria) com valor igual ao total da fatura e vencimento igual ao da fatura. O valor acompanha a fatura enquanto ela está `OPEN`.
- **RN-95** — Pagar a fatura é uma `TRANSFER` da conta pagadora para a conta do cartão, alocada à obrigação da fatura. Nunca uma `EXPENSE`, para não contar o gasto duas vezes.
- **RN-96** — Pagamento parcial da fatura (rotativo), juros do cartão e estorno de compras: a definir na fase.
- **Consequência registrada:** nos relatórios mensais, uma compra parcelada no cartão aparece inteira no mês da compra (decisão do documento original: "a despesa será reconhecida na compra").

### Empréstimos e financiamentos

- **RN-97** — O contrato gera um plano de parcelamento `LOAN` cujas parcelas geram obrigações, como no parcelamento manual. Amortização e juros por parcela podem ser informados (`principal_amount`, `interest_amount`).
- **A definir na fase:** como registrar o recebimento do valor emprestado (não é receita), sistema de amortização (Price/SAC) e cálculo do saldo devedor.
