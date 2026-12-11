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
| Saldo inicial | Movimentação que diz quanto a conta tinha no início de um dia; o saldo atual parte dela (RN-03). Não é receita nem despesa | `transactions` (`OPENING_BALANCE`) |
| Lançamento previsto | Valor com data prevista que ainda vai sair (**a pagar**, direção `OUT`) ou entrar (**a receber**, direção `IN`). Não movimenta saldo até ser quitado | `scheduled_entries` |
| Quitação | Movimentação que paga (OUT) ou recebe (IN) um ou mais lançamentos previstos | `transactions` + `payment_allocations` |
| Alocação | Quanto de uma quitação foi para cada lançamento previsto | `payment_allocations` |
| Recorrência | Regra que gera lançamentos previstos periodicamente (aluguel, internet, salário) | `recurrence_rules` |
| Parcelamento | Compromisso dividido em parcelas | `installment_plans`, `installments` |
| Fatura | Conjunto das compras de um cartão que vencem numa mesma data | `invoices`, `invoice_items` |
| Hoje | A data atual no fuso do tenant (`tenants.timezone`, padrão `America/Campo_Grande`) | — |

## Enums

| Enum | Valores |
|---|---|
| Status do usuário | `ACTIVE`, `BLOCKED` |
| Status do tenant | `ACTIVE`, `SUSPENDED`, `CLOSED` |
| Papel no tenant | `OWNER` (MVP), `ADMIN`, `MEMBER` (futuro) |
| Status do vínculo | `ACTIVE`, `REMOVED` |
| Tipo de conta | `BANK`, `WALLET`, `CASH`, `CREDIT_CARD` (a partir da fase 5) |
| Tipo de categoria | `INCOME`, `EXPENSE` |
| Tipo de movimentação | `INCOME`, `EXPENSE`, `TRANSFER`, `OPENING_BALANCE` (saldo inicial) |
| Status da movimentação | `POSTED`, `CANCELED` |
| Meio de pagamento | `PIX`, `BOLETO`, `DEBIT_CARD`, `CREDIT_CARD`, `CASH`, `BANK_TRANSFER`, `AUTO_DEBIT`, `OTHER` |
| Direção do lançamento previsto | `OUT` (a pagar), `IN` (a receber) |
| Origem do lançamento previsto | `MANUAL`, `RECURRENCE`, `INSTALLMENT`, `INVOICE` (a partir da fase 5) |
| Status gravado do lançamento previsto | `PENDING`, `PARTIALLY_PAID`, `PAID`, `CANCELED` (na interface, para `IN`: "Parcialmente recebido", "Recebido") |
| Status efetivo do lançamento previsto (API) | os anteriores + `OVERDUE` |
| Frequência | `DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY` |
| Origem do parcelamento | `MANUAL` (fase 4), `CREDIT_CARD` (fase 5), `LOAN` (pós-MVP) |
| Bandeira do cartão | `VISA`, `MASTERCARD`, `ELO`, `AMEX`, `HIPERCARD`, `OTHER` |
| Status do lote de importação | `PROCESSING`, `READY`, `CONFIRMED`, `CANCELED`, `FAILED` |
| Status da linha importada | `VALID`, `INVALID`, `DUPLICATE`, `IGNORED`, `IMPORTED` |
| Direção da linha importada | `IN`, `OUT` |
| Tipo da linha importada | `INCOME`, `EXPENSE`, `TRANSFER`, `SETTLEMENT` |

---

## Acesso e multitenancy

- **RN-60** — Todo cadastro cria, na mesma transação de banco: o usuário, um tenant chamado "Finanças de {primeiro nome}", o vínculo `OWNER` e a cópia de `default_categories` para `categories` do novo tenant. O tenant nasce no fuso do aparelho de quem se cadastra, que o navegador informa (o sistema do aparelho o acerta pela rede ou pela localização). Um fuso ausente ou desconhecido vira o padrão `America/Campo_Grande`.
- **RN-61** — Um usuário só acessa um tenant com vínculo `ACTIVE` em `tenant_members` e tenant `ACTIVE`. O tenant ativo vem do header `X-Tenant-Id` e é validado em toda requisição; caso contrário, 403.
- **RN-62** — Todo registro referenciado por outro pertence ao mesmo tenant (FK composta + RLS). Um id de outro tenant se comporta como inexistente (404), nunca como "sem permissão", para não revelar que existe.
- **RN-63** — O e-mail é único na plataforma, sem diferenciar maiúsculas e minúsculas (gravado em minúsculas).

## Contas e categorias

- **RN-01** — Uma conta só pode ser excluída enquanto nada a referencia (movimentações, inclusive o saldo inicial e as canceladas, lançamentos previstos, regras, cartões, importações). Depois disso, só pode ser arquivada (`is_active = false`), e **só com saldo atual zero**, para que o dinheiro não suma dos totais. Conta arquivada não aparece nas listas de seleção, não recebe movimentações novas, não pode ser editada e continua nos relatórios e no histórico. As movimentações dela também não podem ser editadas nem canceladas, porque isso mudaria o saldo de uma conta arquivada. Pode ser reativada.
- **RN-02** — Categorias seguem a mesma regra de exclusão e arquivamento, sem a condição de saldo. O tipo (`INCOME`/`EXPENSE`) de uma categoria em uso não pode ser alterado.

## Movimentações

- **RN-03** — **Saldo da conta.** O saldo parte da movimentação **Saldo inicial** da conta (`OPENING_BALANCE`): quanto a conta tinha no **início** de um dia. Ela é opcional, e cada conta tem no máximo uma não cancelada. *(Até a fase 2, o saldo inicial era um campo da conta. Virou movimentação a pedido do usuário em 2026-12-07, para que tudo o que forma o saldo apareça na lista de movimentações.)*
  - Efeito de cada movimentação `POSTED`: `OPENING_BALANCE` soma o próprio valor, que pode ser zero ou negativo; `INCOME` soma na conta; `EXPENSE` subtrai; `TRANSFER` subtrai da origem e soma no destino.
  - **Saldo atual** = soma dos efeitos das movimentações `POSTED` da conta com data ≥ a data do saldo inicial. Sem saldo inicial, todas as movimentações da conta contam.
  - Movimentações anteriores à data do saldo inicial são **histórico**: já estão contidas no saldo informado e não alteram o saldo atual. Servem para relatórios e para calcular o saldo em datas passadas.
  - Assim, quem informa "hoje tenho R$ 2.000" e depois importa os 3 meses anteriores continua com o saldo atual correto.
  - O saldo inicial não é receita nem despesa: não tem categoria nem meio de pagamento e fica fora dos totais e relatórios de receitas e despesas, como a transferência (RN-05). A descrição é sempre "Saldo inicial".
  - Segue as regras das outras movimentações: data nunca no futuro (RN-07), cancelamento (RN-08) e auditoria (RN-70). Não muda de tipo nem de conta, e nenhuma outra movimentação vira saldo inicial. Para trocar a conta, cancela-se e informa-se de novo na outra.
  - O saldo nunca é gravado; é sempre calculado.
- **RN-04** — Valores são sempre positivos. A direção vem do tipo. Única exceção: o saldo inicial (RN-03), que pode ser zero ou negativo (conta no cheque especial).
- **RN-05** — Transferência não é receita nem despesa: não tem categoria e não entra em relatórios de receitas/despesas. Origem e destino devem ser contas diferentes do mesmo tenant.
- **RN-06** — `INCOME` e `EXPENSE` **sem alocações** exigem categoria do mesmo tipo (receita → categoria `INCOME`, despesa → categoria `EXPENSE`). Quitações (com alocações) não têm categoria própria (`category_id` nulo); a categoria vem de cada lançamento previsto quitado (RN-17).
- **RN-07** — `transaction_date` não pode ser posterior a hoje. O que está no futuro é lançamento previsto, recorrência ou parcela de fatura.
- **RN-08** — **Cancelamento**: a movimentação não é apagada. Recebe `status = CANCELED`, data, autor e motivo (obrigatório). Sai do saldo e dos relatórios e continua visível no histórico com o filtro "mostrar canceladas". Cancelamento não pode ser desfeito; para corrigir, cria-se uma nova movimentação.
- **RN-09** — **Edição**:

  | Situação | Pode editar | Não pode editar |
  |---|---|---|
  | Movimentação comum (sem alocações, não importada, não é compra no cartão) | tudo: descrição, observações, categoria, meio de pagamento, valor, data, tipo, conta e destino | — |
  | Movimentação importada (`import_fingerprint` preenchido) | descrição, observações, categoria, meio de pagamento | valor, data, tipo e conta, que identificam a linha do extrato (RN-54) |
  | Quitação (com alocações) | descrição, observações, data, meio de pagamento | valor, conta, tipo (não tem categoria, RN-06) |
  | Compra no cartão | descrição, observações, categoria | valor, data e conta, que definem a fatura (RN-93) |
  | Cancelada | nada | — |

  O que não pode ser editado se corrige cancelando e lançando de novo. Toda edição é auditada com valores antes/depois (RN-70).

## Lançamentos previstos (a pagar e a receber)

- **RN-10** — Cadastrar um lançamento previsto não altera nenhum saldo. Dinheiro só sai ou entra quando a quitação é registrada.
- **RN-11** — **Status gravado**, recalculado na mesma transação de banco sempre que uma quitação é registrada ou cancelada, ou o valor do lançamento muda:
  - valor quitado = Σ `amount` das alocações cujas transações estão `POSTED`;
  - quitado = 0 → `PENDING`; 0 < quitado < valor → `PARTIALLY_PAID`; quitado = valor → `PAID`;
  - `CANCELED` só muda por ação do usuário (RN-13) ou pela regra das faturas (RN-94).
- **RN-12** — **Atraso é calculado, não gravado.** Status efetivo devolvido pela API: `OVERDUE` quando o status gravado é `PENDING` ou `PARTIALLY_PAID` e `due_date` < hoje; caso contrário, o próprio status gravado. Vale para as duas direções (um salário não recebido também fica atrasado).
- **RN-13** — **Cancelar lançamento previsto**: exige motivo. Se houver quitações ativas, elas continuam valendo e o restante é encerrado (perdão, renegociação, valor que não veio). Lançamento `PAID` não pode ser cancelado; cancela-se a quitação antes.
- **RN-14** — **Editar lançamento previsto**: permitido enquanto não estiver `PAID` nem `CANCELED`. A direção nunca muda. O valor não pode ficar abaixo do que já foi quitado; se ficar igual, o status passa a `PAID`. Lançamentos de fatura (`INVOICE`) não são editados diretamente (RN-94).
- **RN-15** — **Registrar quitação** é uma operação atômica: cria a transação, cria as alocações e recalcula o status dos lançamentos envolvidos. Ou tudo acontece, ou nada. Regras:
  - Os lançamentos envolvidos são travados (`SELECT ... FOR UPDATE`) antes do cálculo, para evitar que duas quitações simultâneas ultrapassem o valor previsto.
  - Só lançamentos `PENDING` ou `PARTIALLY_PAID` podem ser quitados.
  - Todos os lançamentos de uma mesma quitação têm a mesma direção.
  - Para cada lançamento: Σ `amount` das alocações ativas ≤ valor do lançamento.
  - `interest_amount` ≥ 0; 0 ≤ `discount_amount` < `amount` (desconto de 100% é cancelamento, RN-13).
  - Valor da transação = Σ (`amount` + `interest_amount` − `discount_amount`) das suas alocações. Quitação é sempre totalmente alocada.
  - Tipo da transação: `OUT` comum → `EXPENSE`; `IN` → `INCOME`; `OUT` de fatura (`INVOICE`) → `TRANSFER` da conta pagadora para a conta do cartão, com uma única alocação.
  - Uma mesma transação não mistura lançamentos comuns e de fatura.
  - A conta sugerida é a `financial_account_id` do lançamento, se houver. A conta usada não pode ser `CREDIT_CARD` (compras no cartão seguem a RN-91).
- **RN-16** — **Cancelar quitação** = cancelar a transação (RN-08). As alocações permanecem gravadas, mas deixam de contar, e o status de cada lançamento afetado é recalculado na mesma transação de banco.
- **RN-17** — **Relatórios por categoria** usam o valor em dinheiro, na data da transação:
  - transação `INCOME`/`EXPENSE` sem alocações → valor total na categoria da transação;
  - transação `INCOME`/`EXPENSE` com alocações → para cada alocação, `amount + interest_amount − discount_amount` na categoria do lançamento;
  - transações `TRANSFER` (inclusive pagamento de fatura) não entram.

  Juros e descontos também podem ser totalizados à parte.
- **RN-18** — A categoria de um lançamento previsto tem o tipo da sua direção: `OUT` → `EXPENSE`; `IN` → `INCOME`. Lançamentos de fatura não têm categoria.
- **RN-19** — Ao registrar manualmente uma receita ou despesa parecida com um lançamento previsto aberto (mesma direção, valor igual e vencimento até 7 dias de distância), a interface pergunta se ela quita esse lançamento. Se sim, o registro vira uma quitação (RN-15). Isso evita que o salário recebido apareça de novo como "a receber".

## Recorrências

- **RN-20** — A recorrência gera lançamentos previstos (`source_type = RECURRENCE`), na direção da regra, para cada ocorrência com data ≤ hoje + **60 dias** (horizonte configurável). Cada lançamento gerado copia direção, descrição, valor, categoria e conta prevista da regra, com `due_date = recurrence_date`. `start_date` pode estar no passado, mas só define o dia de referência: ocorrências anteriores ao dia em que a regra foi criada **não** são geradas (ninguém quer 24 contas de internet vencidas). Se a ocorrência do mês corrente já passou e ainda importa, o usuário a lança manualmente.
- **RN-21** — Cálculo das datas a partir de `start_date`, a cada `interval_count` unidades de `frequency`:
  - `DAILY`/`WEEKLY`: soma de dias/semanas.
  - `MONTHLY`: mesmo dia de `start_date`; se o mês não tiver esse dia, usa o último dia do mês (dia 31 → 30/04, 28 ou 29/02). O mês seguinte volta ao dia original.
  - `YEARLY`: mesmo dia e mês; 29/02 vira 28/02 em anos não bissextos.
  - Nenhuma ocorrência depois de `end_date`.
- **RN-22** — A geração é **idempotente**: a unicidade `(recurrence_rule_id, recurrence_date)` impede duplicar uma ocorrência, inclusive em execuções simultâneas (inserção que ignora conflito). Ocorrência cancelada pelo usuário não é gerada de novo.
- **RN-23** — `next_occurrence` avança após cada geração e fica nula quando a regra termina.
- **RN-24** — A geração roda: (a) ao criar ou alterar uma regra; (b) em um job diário às 03:00 (`America/Campo_Grande`). O job percorre os tenants ativos, cada um em sua própria transação com o contexto do tenant definido. A falha em um tenant não interrompe os outros e é registrada no log.
- **RN-25** — **Alterar a regra.** Podem mudar: descrição, valor, categoria, conta prevista e `end_date`. **Não** podem mudar: `direction`, `frequency`, `interval_count` e `start_date`; para mudar a agenda, encerra-se a regra e cria-se outra (a interface pode fazer os dois passos de uma vez). A alteração afeta as ocorrências ainda não geradas; o usuário pode optar por aplicá-la também aos lançamentos já gerados que estejam `PENDING`, sem quitações e com vencimento a partir de hoje.
- **RN-26** — **Desativar a regra ou antecipar `end_date`** interrompe a geração e recalcula `next_occurrence`. O usuário escolhe se os lançamentos já gerados, `PENDING`, sem quitações e fora da nova vigência são cancelados (motivo: "Recorrência encerrada") ou mantidos.
- **RN-27** — O usuário pode alterar o vencimento de uma ocorrência gerada (por exemplo, para o próximo dia útil) sem afetar a regra nem a unicidade. Ajuste automático para dias úteis e feriados fica fora do MVP.

## Parcelamentos (boleto, carnê)

- **RN-30** — Criar um parcelamento `MANUAL` gera, numa única transação de banco, o plano, as N parcelas e N lançamentos previstos a pagar (`direction = OUT`, `source_type = INSTALLMENT`), um por parcela. As parcelas (`installments`) são o **cronograma original** e nunca mudam. O valor e o vencimento **vigentes** ficam no lançamento previsto, que pode ser editado pelas regras normais (RN-14, RN-27). A tela do parcelamento mostra os dois quando divergirem.
- **RN-31** — O usuário informa o valor total ou o valor de cada parcela (total = parcela × N).
- **RN-32** — **Arredondamento**: parcela base = total ÷ N truncado em 2 casas; os centavos restantes vão para a 1ª parcela. Ex.: R$ 1.000,00 em 3x → 333,34 + 333,33 + 333,33.
- **RN-33** — Vencimentos mensais a partir de `first_due_date`, com a regra de fim de mês da RN-21.
- **RN-34** — Descrição de cada lançamento: `"{descrição do plano} ({k}/{N})"`.
- **RN-35** — Cancelar o parcelamento exige motivo (`cancel_reason`) e cancela os lançamentos ainda sem quitação, com o motivo "Parcelamento cancelado: {motivo}". Os quitados ou parcialmente quitados permanecem como estão.
- **RN-36** — No parcelamento `MANUAL`, a despesa é reconhecida a cada parcela paga (cada pagamento é uma `EXPENSE`), e não na criação do plano.
- **RN-37** — Parcelamentos são sempre a pagar no MVP. Valores a receber em parcelas são lançados como lançamentos previstos manuais ou recorrência com `end_date`.

## Cartões de crédito (fase 5 — básico)

- **RN-90** — O cartão é uma conta `CREDIT_CARD` com um registro em `credit_cards` (1:1), criados juntos. O nome do cartão é o nome da conta.
- **RN-91** — **Compra** = `EXPENSE` na conta do cartão, na data da compra, pelo valor **total**, mesmo se parcelada, com a categoria do gasto. O saldo da conta do cartão fica negativo (dívida). **Limite disponível** = limite + saldo da conta do cartão.
- **RN-92** — **Datas da fatura.** A fatura do mês de referência M vence no dia `due_day` de M. Ela fecha no dia `closing_day` de M quando `closing_day` < `due_day`, ou no dia `closing_day` do mês anterior caso contrário. Dias inexistentes viram o último dia do mês. Ex.: fecha 3, vence 10 → fatura de março fecha 03/03 e vence 10/03; fecha 28, vence 5 → fatura de março fecha 28/02 e vence 05/03.
- **RN-93** — **Em qual fatura cai a compra**: na primeira fatura cujo fechamento é **posterior** à data da compra. Compra no dia do fechamento cai na fatura seguinte. Na compra parcelada, a parcela k cai k−1 faturas depois da primeira. Faturas são criadas quando o primeiro item chega.
- **RN-94** — **Lançamento previsto da fatura**: cada fatura tem um lançamento a pagar (`source_type = INVOICE`, sem categoria) com vencimento igual ao da fatura e valor sempre igual ao total da fatura (soma dos itens). Quando o total muda, o valor do lançamento acompanha e o status é recalculado (RN-11). Se o total chegar a zero sem nada pago, o lançamento é cancelado ("Fatura sem lançamentos") e reaberto se novos itens chegarem.
- **RN-95** — Compra parcelada: plano `CREDIT_CARD` ligado à transação da compra, com parcelas (RN-32 para arredondamento) e um `invoice_item` por parcela. Parcelas de cartão **não** geram lançamentos previstos próprios: entram no total das faturas.
- **RN-96** — **Pagar a fatura** = `TRANSFER` da conta pagadora para a conta do cartão, alocada ao lançamento da fatura (RN-15). Nunca uma `EXPENSE`, para não contar o gasto duas vezes. Pagamento menor que o total deixa a fatura `PARTIALLY_PAID`; o restante continua em aberto nessa fatura (sem cálculo de rotativo no MVP).
- **RN-97** — Uma compra não pode cair numa fatura já `PAID`, nem ser cancelada se isso deixar o total de alguma fatura abaixo do que já foi pago nela. Nesses casos, a operação é recusada com explicação; para devolver parte do valor depois de paga, use o estorno (RN-110).
- **RN-98** — Cancelar uma compra (RN-08) faz seus itens deixarem de contar no total das faturas (os itens continuam gravados) e cancela o plano de parcelas, se houver.
- **RN-99** — A fatura está **aberta** enquanto hoje < data de fechamento e **fechada** depois. Isso é calculado, não gravado.
- **Consequência registrada:** nos relatórios mensais, uma compra parcelada no cartão aparece inteira no mês da compra (decisão do documento original: "a despesa será reconhecida na compra").
- **Fora do MVP:** rotativo, juros e encargos do cartão, estorno de compras, cartões adicionais, importação de fatura (CSV do cartão).

## Dashboard e agenda (detalhes definidos no início da fase 6)

- **RN-40** — O dashboard mostra pelo menos: saldo total das contas ativas que **não** são cartão; total das faturas em aberto; receitas e despesas do mês; lançamentos atrasados; a pagar e a receber nos próximos 7 e 30 dias; despesas por categoria no mês; fluxo mensal (receitas × despesas) dos últimos 6 meses.
- **RN-41** — A agenda mostra os lançamentos previstos (a pagar, a receber e faturas) por data de vencimento num calendário mensal, com status efetivo, e permite registrar a quitação a partir dela.
- **RN-42** — **Saldo projetado** até a data D = saldo atual das contas ativas que não são cartão + Σ restante dos lançamentos `IN` abertos com vencimento ≤ D − Σ restante dos lançamentos `OUT` abertos com vencimento ≤ D (as faturas entram como `OUT`). A dívida do cartão entra pelas faturas, não pelo saldo da conta do cartão, para não ser contada duas vezes.

## Importação (fase 7)

- **RN-50** — Fluxo: envio do arquivo → leitura → linhas em `import_rows` → revisão pelo usuário → confirmação → criação das transações. **Nada é gravado em `transactions` antes da confirmação.**
- **RN-51** — Formatos: CSV (separador `;` ou `,`, codificação UTF-8 ou ISO-8859-1) e XLSX. Limite de 5 MB e 5.000 linhas por arquivo. Cada importação é feita para uma conta `BANK`, `WALLET` ou `CASH` escolhida pelo usuário (fatura de cartão fica fora do MVP). O usuário mapeia as colunas: data, descrição e valor (único com sinal, ou colunas separadas de débito e crédito).
- **RN-52** — Validação por linha: data válida e não futura; valor numérico (aceita formato brasileiro `1.234,56`) e diferente de zero; descrição não vazia. Valor negativo ou de débito → direção `OUT`; positivo ou de crédito → `IN`. Na fatura de cartão, em que o gasto vem positivo (escolha do passo 2, sugerida pelo arquivo), a coluna única com sinal vale ao contrário: positivo → `OUT` e negativo → `IN`. Linhas com erro ficam `INVALID`, com as mensagens em `errors`.
- **RN-52a** — **Tipo de cada linha** (`row_type`), sugerido pela direção e ajustável na revisão:

  | Tipo | Direção | O usuário informa | Ao confirmar, cria |
  |---|---|---|---|
  | `INCOME` | IN | categoria de receita | transação `INCOME` |
  | `EXPENSE` | OUT | categoria de despesa | transação `EXPENSE` |
  | `TRANSFER` | IN ou OUT | a outra conta própria | transação `TRANSFER` (OUT: esta conta → outra; IN: outra → esta) |
  | `SETTLEMENT` | IN ou OUT | o lançamento previsto quitado, da mesma direção (inclusive fatura de cartão) | quitação (RN-15) com uma alocação: principal = menor valor entre a linha e o restante do lançamento; o que exceder vira `interest_amount` |

  Uma linha `SETTLEMENT` só aponta para lançamentos `PENDING`/`PARTIALLY_PAID`. A revisão sugere lançamentos abertos da mesma direção com valor igual e vencimento próximo da data da linha (é assim que o salário do extrato quita o salário previsto).
- **RN-53** — **Idempotência do arquivo**: o mesmo arquivo (mesmo SHA-256) para a mesma conta é recusado enquanto existir lote `PROCESSING`, `READY` ou `CONFIRMED` dele.
- **RN-54** — **Idempotência da linha**: `fingerprint` = SHA-256 de `conta do extrato | data | valor | direção | descrição normalizada | ordem da ocorrência`, em que a ordem conta quantas linhas idênticas apareceram antes no mesmo arquivo (dois cafés iguais no mesmo dia geram fingerprints diferentes). Linha cujo fingerprint já existe em `transactions` do tenant fica `DUPLICATE` e não é importada. A descrição normalizada é a descrição sem espaços extras, em minúsculas e sem acentos. O fingerprint usa a direção (e não o tipo escolhido na revisão) para não mudar quando o usuário reclassifica a linha.
- **RN-55** — Linhas que coincidem em data e valor com uma transação já existente que movimente a mesma conta (lançada manualmente, uma quitação registrada pelo app ou uma transferência vinda de outra conta, inclusive a importada pelo extrato da outra conta) são sinalizadas como **possível duplicata** na revisão. Não são bloqueadas, e a sugestão padrão é ignorá-las.
- **RN-56** — Na revisão o usuário pode ajustar tipo, categoria, conta de contrapartida, lançamento previsto e descrição, ignorar linhas (`IGNORED`) e cancelar o lote. Uma linha só pode ser confirmada com as informações exigidas pelo seu tipo (RN-52a).
- **RN-57** — A confirmação cria, numa única transação de banco, o que cada linha `VALID` não ignorada exige (RN-52a), grava o `import_fingerprint` na transação, marca a linha como `IMPORTED` com o `transaction_id` e o lote como `CONFIRMED`.
- **RN-58** — O arquivo enviado não é guardado depois de lido; ficam apenas as linhas em `import_rows`.
- **RN-59** — Transações importadas podem ser canceladas e ter descrição, observações, categoria e meio de pagamento editados. Valor, data, tipo e conta **não** mudam, porque formam o fingerprint (RN-09). Uma transação importada e depois cancelada mantém o fingerprint: reimportar o mesmo extrato não a traz de volta.

## Auditoria

- **RN-70** — Geram registro em `audit_logs`, na mesma transação de banco da operação: criação, edição e cancelamento de movimentações (inclusive o saldo inicial) e lançamentos previstos; registro e cancelamento de quitações; criação, alteração e desativação de recorrências, parcelamentos e cartões; exclusão, arquivamento e reativação de contas e categorias; confirmação de importação. Edições guardam os valores antes e depois.

## Datas e valores

- **RN-80** — "Hoje", "vencido" e "mês atual" são sempre calculados no fuso do tenant.
- **RN-81** — Cálculos monetários usam `BigDecimal` com escala 2. Arredondamento `HALF_UP`, exceto na divisão de parcelas (RN-32).

---

## Pós-MVP (regras previstas, revistas no início de cada fase)

### Empréstimos e financiamentos

- **RN-100** — O contrato gera um plano de parcelamento `LOAN` cujas parcelas geram lançamentos a pagar, como no parcelamento manual (descrição `"{nome} ({k}/{N})"`, categoria do contrato, vencimentos mensais a partir do primeiro). Cada parcela guarda amortização e juros (`principal_amount`, `interest_amount`) quando o sistema os calcula.
- **RN-101** — **Recebimento:** se o contrato informa a conta que recebeu o dinheiro, é criada a movimentação `LOAN_DISBURSEMENT` ("Empréstimo recebido"), na data do contrato, sem categoria: soma ao saldo da conta e **não** entra nas receitas. Financiamento pago direto ao vendedor não tem conta.
- **RN-102** — **Parcelas são despesa quando pagas** (regime de caixa, como RN-36), na categoria do contrato. A quitação segue a RN-15.
- **RN-103** — **Cronograma**, com a taxa mensal `i` em fração e o arredondamento `HALF_UP` em 2 casas:
  - **Price:** parcela fixa `P·i / (1 − (1 + i)^−n)` (com `i = 0`, `P / n`). Juros de cada mês = saldo × `i`; amortização = parcela − juros. A última parcela amortiza o saldo que sobrou e absorve o arredondamento.
  - **SAC:** amortização fixa `P / n` (a última absorve o arredondamento); juros = saldo × `i`; parcela = amortização + juros.
  - **Parcela informada:** todas as parcelas com o valor dado. Sem taxa, juros e amortização ficam em branco; o total de juros é o total das parcelas − o valor recebido.
- **RN-104** — **Saldo devedor** = soma da amortização das parcelas cujo lançamento não está pago. Na parcela informada, a soma das parcelas em aberto (o que falta pagar, juros incluídos).
- **RN-105** — **Situação:** `ACTIVE`; **quitado** quando todas as parcelas estão pagas (calculado, não gravado); `CANCELED` pelo usuário.
- **RN-106** — **Cancelar o contrato** cancela as parcelas em aberto (com o motivo "Contrato cancelado: {motivo}") e o recebimento, se houver. As parcelas já pagas continuam, com as quitações.

### Planos e assinatura (fase 13, docs/architecture.md §10.16)

- **RN-140** — O plano vale por espaço. Sem assinatura gravada, o espaço tem o Pro em teste por `TRIAL_DAYS` dias (padrão 14) desde a criação; depois, Grátis.
- **RN-141** — Os espaços que já existiam quando a fase 13 entrou ganham o Pro como cortesia, sem fim.
- **RN-142** — **Recursos Pro:** importar extratos, estorno, encargo e levar saldo da fatura, empréstimos, notificações (avisos e limites) e convidar pessoas. No Grátis, criar ou executar um deles responde 402 ("Este recurso faz parte do plano Pro."); o que já existe continua visível e pode ser editado ou cancelado. O job de avisos pula os espaços no Grátis.
- **RN-143** — Só o dono assina e cancela. Assinar cria no Mercado Pago uma assinatura mensal com o preço `PRO_PRICE` (padrão R$ 19,90) e a referência do espaço; a pessoa paga lá e volta para `/plano`.
- **RN-144** — A situação vem do Mercado Pago:
  - autorizada → `ACTIVE` (Pro);
  - pausada ou pendente depois de autorizada → `PAST_DUE` (Pro até 3 dias depois do fim do período);
  - cancelada → `CANCELED` (Pro até o fim do período pago, depois Grátis).
- **RN-145** — O webhook só é aceito com a assinatura `x-signature` válida (HMAC-SHA256 com a chave secreta). A situação é sempre lida da API do Mercado Pago, nunca do corpo do aviso.
- **RN-146** — Sem as credenciais do Mercado Pago, "Assinar" responde 503 ("O pagamento ainda não está disponível.").
- **RN-147** — O preço do Pro e os dias de teste ficam na configuração e mudam sem alterar o código.

### Notificações (fase 12, docs/architecture.md §10.15)

- **RN-130** — **Preferências** por pessoa e espaço. Padrões: vencimentos ligado, 3 dias antes; resumo da fatura ligado, a cada 3 dias; limites ligado; e-mail desligado. Dias antes: 0 a 15 (0 = só no dia). A cada: 1 a 30 dias.
- **RN-131** — **Vencimentos:** lançamentos a pagar pendentes ou parciais que não são fatura de cartão. Aviso N dias antes (se N > 0), no dia e, se continuar em aberto, no dia seguinte. O valor é o que falta pagar.
- **RN-132** — **Fatura:** aviso N dias antes do vencimento (se N > 0) e no dia, para fatura com valor a pagar.
- **RN-133** — **Resumo da fatura:** nos dias em que o número de dias desde 01/01/2000 é múltiplo de X, um aviso por cartão ativo cuja fatura atual tenha total maior que zero.
- **RN-134** — **Limites de gasto** do espaço: um para o total do mês (sem categoria) e no máximo um por categoria de despesa, com valor maior que zero. O gasto é o mesmo "despesas do mês" do dashboard. Um aviso por limite e mês ao chegar a 80% e outro ao chegar a 100%.
- **RN-135** — Cada aviso tem uma chave única por pessoa e espaço: o job pode rodar de novo no mesmo dia sem repetir avisos.
- **RN-136** — **E-mail:** com o e-mail ligado, um e-mail por pessoa e espaço por dia, com os avisos novos. Sem SMTP, vai para o log.
- **RN-137** — Abrir um aviso marca como lido; "Marcar todas como lidas" marca o resto. O job apaga os lidos com mais de 90 dias.

### Compartilhamento (fase 11, docs/architecture.md §10.14)

- **RN-120** — **Convite:** só dono e administrador convidam, com e-mail e papel `ADMIN` ou `MEMBER`. Vale por 7 dias. O link leva um token aleatório de 32 bytes, guardado só pelo hash (SHA-256). Há no máximo um convite pendente por e-mail e espaço (convidar de novo substitui o anterior). Quem já é membro ativo não é convidado.
- **RN-121** — **Aceitar:** só quem está logado com o mesmo e-mail do convite (sem diferenciar maiúsculas). A pessoa vira membro ativo com o papel do convite (quem tinha sido removido volta), e o convite fica aceito. Convite vencido, cancelado ou já usado é recusado.
- **RN-122** — **Reenviar** gera token e prazo novos; o link anterior deixa de valer. **Cancelar** invalida o link.
- **RN-123** — **Papéis:** o dono troca o papel de administradores e membros. Ninguém vira dono, e o dono não muda de papel.
- **RN-124** — **Remover:** o dono remove qualquer pessoa, menos a si; o administrador remove só membros. **Sair:** qualquer um, menos o dono. Quem sai ou é removido perde o acesso na hora (o vínculo fica `REMOVED`).
- **RN-125** — O e-mail do convite sai pelo SMTP. Sem SMTP, o link vai para o log, como o da senha esquecida.

### Cartão avançado (fase 9, docs/architecture.md §10.12)

- **RN-110** — **Estorno** = movimentação `REFUND` na conta do cartão, ligada à compra (`refunded_transaction_id`), com a categoria da compra. Soma ao saldo da conta do cartão e desconta o gasto da categoria no mês da sua data.
- **RN-111** — Só compras no cartão (`EXPENSE` ativa numa conta `CREDIT_CARD`) recebem estorno. A soma dos estornos ativos de uma compra não passa do valor dela. A data do estorno não é anterior à da compra nem futura.
- **RN-112** — O estorno vira um item negativo (`REFUND`) na fatura em que cairia uma compra na data do estorno (RN-93); se essa fatura já tem algum pagamento, vai para a primeira seguinte sem pagamento. A fatura pode ficar com total negativo: é **crédito** ("Crédito de R$ X"), o lançamento a pagar dela é cancelado (RN-94) e o crédito pode ser levado para a fatura seguinte (RN-115).
- **RN-113** — Cancelar o estorno (RN-08) faz o item deixar de contar; o total da fatura volta a subir. Uma compra com estorno ativo não pode ser cancelada ("Cancele os estornos antes").
- **RN-114** — **Encargo** = `EXPENSE` na conta do cartão que entra na fatura escolhida (aberta ou fechada, nunca paga), com item `CHARGE`. A categoria sugerida é "Impostos e taxas".
- **RN-115** — **Levar o saldo para a próxima fatura**: só em fatura fechada (RN-99) com saldo (total − pago) diferente de zero. Cria o par `CARRYOVER` ("Saldo da fatura de {mês}"): −saldo nesta e +saldo na seguinte (com crédito, os sinais se invertem). Esta fatura fica com total igual ao pago: o lançamento dela fica `PAID` ou, sem pagamento, cancelado (RN-94). A fatura seguinte é criada se faltar e não pode estar paga.
- **RN-116** — Juros e IOF informados no rotativo viram encargos (RN-114) na fatura seguinte, com as descrições "Juros do rotativo" e "IOF do rotativo".
- **Fora da fase 9:** cartões adicionais, antecipação de parcelas, saque, cashback e importação da fatura do cartão.
