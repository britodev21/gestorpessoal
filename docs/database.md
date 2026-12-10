# Banco de dados — Gestor Pessoal

> Modelo de dados de referência. As migrações Flyway implementam exatamente o que está aqui. Regras de negócio que não cabem em restrições de banco estão em [`business-rules.md`](business-rules.md).

Status: **proposta para aprovação** — 2026-12-06 · PostgreSQL 18

---

## 1. Convenções

| Tema | Regra |
|---|---|
| Nomes | Inglês, `snake_case`, tabelas no plural |
| Chave primária | `id UUID PRIMARY KEY DEFAULT uuidv7()` |
| Tenant | Toda tabela do domínio financeiro tem `tenant_id UUID NOT NULL REFERENCES tenants(id)` e `UNIQUE (tenant_id, id)` |
| Chaves estrangeiras entre tabelas do tenant | **Sempre compostas**: `FOREIGN KEY (tenant_id, x_id) REFERENCES x (tenant_id, id)`. Assim o banco impede, por exemplo, uma transação do tenant A apontar para uma conta do tenant B. Com `x_id` nulo, a FK não é verificada (MATCH SIMPLE). |
| Dinheiro | `NUMERIC(15,2)`. Em movimentos, sempre **positivo** (`CHECK (amount > 0)`); o tipo define a direção. Única exceção: o saldo inicial (`transaction_type = 'OPENING_BALANCE'`), que pode ser zero ou negativo. |
| Datas de negócio | `DATE` (vencimento, data da movimentação, competência) |
| Instantes do sistema | `TIMESTAMPTZ` (`created_at`, `updated_at`, `canceled_at`, ...) |
| Auditoria de linha | `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`; `updated_at TIMESTAMPTZ NOT NULL DEFAULT now()` nas tabelas editáveis (atualização a critério do implementador: Hibernate ou trigger) |
| Enums | `VARCHAR(30)` + `CHECK (col IN (...))`; no Java, `@Enumerated(EnumType.STRING)` |
| Exclusão | Movimentos financeiros (transações, lançamentos previstos, alocações, parcelamentos, recorrências, importações, auditoria) **nunca são apagados**: são cancelados ou desativados, e o papel da aplicação não tem permissão de DELETE neles. Contas e categorias podem ser excluídas só enquanto nada as referencia (as FKs impedem o resto); depois disso, são arquivadas (`is_active = false`). |
| Moeda | `CHAR(3)` com `CHECK (currency = 'BRL')` enquanto só houver BRL. Liberar outras moedas será uma migração consciente. |

Nas tabelas abaixo, "PK", "FK" e "UQ" indicam chave primária, estrangeira e unicidade. `tenant_id`, `created_at` e `updated_at` seguem as convenções acima.

## 2. Diagramas entidade-relacionamento

Os vínculos `tenant_id` de cada tabela com `TENANTS` foram omitidos nos diagramas 2.2 e 2.3 para legibilidade: **toda** tabela desses diagramas pertence a um tenant.

### 2.1 Identidade e plataforma

```mermaid
erDiagram
    USERS ||--o{ TENANT_MEMBERS : participa
    TENANTS ||--o{ TENANT_MEMBERS : possui
    USERS ||--o{ REFRESH_TOKENS : autentica
    USERS ||--o{ PASSWORD_RESET_TOKENS : recupera
    TENANTS ||--o{ AUDIT_LOGS : registra
    USERS |o--o{ AUDIT_LOGS : executa
    PLANS ||--o{ SUBSCRIPTIONS : define
    TENANTS ||--o{ SUBSCRIPTIONS : assina
    TENANTS ||--o{ NOTIFICATIONS : origina
    USERS ||--o{ NOTIFICATIONS : recebe

    USERS {
        uuid id PK
        varchar email UK
        varchar password_hash
        varchar status
    }
    TENANTS {
        uuid id PK
        varchar name
        varchar status
        varchar timezone
    }
    TENANT_MEMBERS {
        uuid id PK
        uuid tenant_id FK
        uuid user_id FK
        varchar role
        varchar status
    }
    REFRESH_TOKENS {
        uuid id PK
        uuid user_id FK
        char token_hash UK
        uuid family_id
        timestamptz expires_at
    }
    PASSWORD_RESET_TOKENS {
        uuid id PK
        uuid user_id FK
        char token_hash UK
        timestamptz expires_at
    }
    AUDIT_LOGS {
        uuid id PK
        uuid tenant_id FK
        uuid user_id FK
        varchar action
        varchar entity_type
        uuid entity_id
    }
    PLANS {
        uuid id PK
        varchar code UK
        numeric price
    }
    SUBSCRIPTIONS {
        uuid id PK
        uuid tenant_id FK
        uuid plan_id FK
        varchar status
    }
    NOTIFICATIONS {
        uuid id PK
        uuid tenant_id FK
        uuid user_id FK
        varchar notification_type
    }
```

### 2.2 Núcleo financeiro (MVP)

```mermaid
erDiagram
    FINANCIAL_ACCOUNTS ||--o{ TRANSACTIONS : "origem"
    FINANCIAL_ACCOUNTS |o--o{ TRANSACTIONS : "destino (transferência)"
    CATEGORIES |o--o{ TRANSACTIONS : classifica
    TRANSACTIONS ||--o{ PAYMENT_ALLOCATIONS : quita
    SCHEDULED_ENTRIES ||--o{ PAYMENT_ALLOCATIONS : "é quitado por"
    CATEGORIES |o--o{ SCHEDULED_ENTRIES : classifica
    FINANCIAL_ACCOUNTS |o--o{ SCHEDULED_ENTRIES : "conta prevista"
    RECURRENCE_RULES |o--o{ SCHEDULED_ENTRIES : gera
    CATEGORIES ||--o{ RECURRENCE_RULES : classifica
    FINANCIAL_ACCOUNTS |o--o{ RECURRENCE_RULES : "conta prevista"
    INSTALLMENT_PLANS ||--|{ INSTALLMENTS : contem
    INSTALLMENTS |o--o| SCHEDULED_ENTRIES : gera
    CATEGORIES |o--o{ INSTALLMENT_PLANS : classifica
    FINANCIAL_ACCOUNTS ||--o{ IMPORT_BATCHES : recebe
    IMPORT_BATCHES ||--|{ IMPORT_ROWS : contem
    IMPORT_ROWS |o--o| TRANSACTIONS : origina
    IMPORT_ROWS }o--o| SCHEDULED_ENTRIES : "quita"

    FINANCIAL_ACCOUNTS {
        uuid id PK
        varchar name
        varchar account_type
        boolean is_active
    }
    CATEGORIES {
        uuid id PK
        varchar name
        varchar category_type
        boolean is_active
    }
    TRANSACTIONS {
        uuid id PK
        varchar transaction_type
        varchar status
        uuid financial_account_id FK
        uuid destination_account_id FK
        uuid category_id FK
        numeric amount
        date transaction_date
    }
    SCHEDULED_ENTRIES {
        uuid id PK
        varchar direction
        varchar source_type
        varchar status
        uuid category_id FK
        numeric amount
        date due_date
        uuid recurrence_rule_id FK
        uuid installment_id FK
    }
    PAYMENT_ALLOCATIONS {
        uuid id PK
        uuid transaction_id FK
        uuid scheduled_entry_id FK
        numeric amount
        numeric interest_amount
        numeric discount_amount
    }
    RECURRENCE_RULES {
        uuid id PK
        varchar direction
        varchar frequency
        int interval_count
        date start_date
        date next_occurrence
    }
    INSTALLMENT_PLANS {
        uuid id PK
        varchar source_type
        numeric total_amount
        int installment_count
    }
    INSTALLMENTS {
        uuid id PK
        uuid installment_plan_id FK
        int number
        numeric amount
        date due_date
    }
    IMPORT_BATCHES {
        uuid id PK
        uuid financial_account_id FK
        char file_sha256
        varchar status
    }
    IMPORT_ROWS {
        uuid id PK
        uuid import_batch_id FK
        int row_number
        varchar fingerprint
        varchar status
        uuid transaction_id FK
    }
```

### 2.3 Cartões (fase 5) e empréstimos (pós-MVP)

```mermaid
erDiagram
    FINANCIAL_ACCOUNTS ||--o| CREDIT_CARDS : "é um"
    CREDIT_CARDS ||--o{ INVOICES : gera
    INVOICES ||--o{ INVOICE_ITEMS : contem
    TRANSACTIONS ||--o{ INVOICE_ITEMS : "lançada em"
    INSTALLMENTS |o--o| INVOICE_ITEMS : "parcela de"
    INVOICES |o--o| SCHEDULED_ENTRIES : "cobrada por"
    TRANSACTIONS |o--o| INSTALLMENT_PLANS : "compra parcelada"
    LOAN_CONTRACTS |o--o| INSTALLMENT_PLANS : agenda

    CREDIT_CARDS {
        uuid id PK
        uuid financial_account_id FK
        numeric credit_limit
        smallint closing_day
        smallint due_day
    }
    INVOICES {
        uuid id PK
        uuid credit_card_id FK
        date reference_month
        date closing_date
        date due_date
        numeric total_amount
    }
    INVOICE_ITEMS {
        uuid id PK
        uuid invoice_id FK
        uuid transaction_id FK
        uuid installment_id FK
        numeric amount
    }
    LOAN_CONTRACTS {
        uuid id PK
        numeric principal_amount
        numeric interest_rate
        int total_installments
        varchar status
    }
```

## 3. Tabelas

### 3.1 Identidade (sem RLS; acessadas apenas pelos módulos `auth`, `user` e `tenant`)

#### `users`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| name | VARCHAR(100) | não | |
| email | VARCHAR(254) | não | UQ; `CHECK (email = lower(email))` — gravado sempre em minúsculas |
| password_hash | VARCHAR(255) | não | |
| status | VARCHAR(30) | não | `ACTIVE`, `BLOCKED`; padrão `ACTIVE` |
| last_login_at | TIMESTAMPTZ | sim | |
| created_at, updated_at | TIMESTAMPTZ | não | |

#### `tenants`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| name | VARCHAR(100) | não | |
| status | VARCHAR(30) | não | `ACTIVE`, `SUSPENDED`, `CLOSED`; padrão `ACTIVE` |
| timezone | VARCHAR(50) | não | fuso do aparelho no cadastro (RN-60); padrão `America/Campo_Grande` (até a fase 1, `America/Sao_Paulo`); define o "hoje" do tenant |
| created_at, updated_at | TIMESTAMPTZ | não | |

#### `tenant_members`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | FK `tenants` |
| user_id | UUID | não | FK `users` |
| role | VARCHAR(30) | não | `OWNER`, `ADMIN`, `MEMBER` (o MVP só cria `OWNER`) |
| status | VARCHAR(30) | não | `ACTIVE`, `REMOVED`; padrão `ACTIVE` |
| created_at, updated_at | TIMESTAMPTZ | não | |

UQ `(tenant_id, user_id)` · índice `(user_id)`.

#### `refresh_tokens`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| user_id | UUID | não | FK `users` |
| token_hash | CHAR(64) | não | UQ; SHA-256 em hexadecimal |
| family_id | UUID | não | igual para todos os tokens de uma mesma cadeia de rotação |
| expires_at | TIMESTAMPTZ | não | |
| revoked_at | TIMESTAMPTZ | sim | |
| replaced_by_id | UUID | sim | FK `refresh_tokens` — token emitido na rotação |
| user_agent | VARCHAR(255) | sim | |
| created_at | TIMESTAMPTZ | não | |

Índices `(user_id)`, `(family_id)`.

#### `password_reset_tokens`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| user_id | UUID | não | FK `users` |
| token_hash | CHAR(64) | não | UQ |
| expires_at | TIMESTAMPTZ | não | |
| used_at | TIMESTAMPTZ | sim | |
| created_at | TIMESTAMPTZ | não | |

### 3.2 Catálogo da plataforma (sem tenant, somente leitura para a aplicação)

#### `default_categories`

Modelo copiado para `categories` de cada novo tenant. Populada por migração.

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| name | VARCHAR(60) | não | |
| category_type | VARCHAR(30) | não | `INCOME`, `EXPENSE` |
| color | VARCHAR(7) | não | `#RRGGBB` |
| icon | VARCHAR(50) | não | chave de ícone do frontend |
| sort_order | INTEGER | não | |

UQ `(category_type, name)`.

Conteúdo inicial (cores e ícones a critério do implementador):

- **EXPENSE**: Moradia, Alimentação, Transporte, Saúde, Educação, Lazer, Compras, Contas e serviços, Impostos e taxas, Outras despesas.
- **INCOME**: Salário, Renda extra, Investimentos, Outras receitas.

### 3.3 Contas e categorias

#### `financial_accounts`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| name | VARCHAR(100) | não | |
| account_type | VARCHAR(30) | não | `BANK`, `WALLET`, `CASH`, `CREDIT_CARD` |
| currency | CHAR(3) | não | padrão `BRL`; `CHECK (currency = 'BRL')` |
| is_active | BOOLEAN | não | padrão `true` |
| created_at, updated_at | TIMESTAMPTZ | não | |

UQ `(tenant_id, id)` · UQ `(tenant_id, lower(name))`.

O saldo **não é armazenado**, e o saldo inicial é uma movimentação (`OPENING_BALANCE`). Ver [RN-03](business-rules.md#movimentações).

> Até a fase 2, a conta tinha as colunas `initial_balance` e `initial_balance_date`. A migração do ajuste da fase 2 transformou cada uma num saldo inicial em `transactions` e removeu as colunas.

> `CREDIT_CARD` só passa a ser aceito na fase 5 (cartões). Até lá, o CHECK lista apenas `BANK`, `WALLET` e `CASH`.

#### `categories`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| name | VARCHAR(60) | não | |
| category_type | VARCHAR(30) | não | `INCOME`, `EXPENSE` |
| color | VARCHAR(7) | não | `CHECK (color ~ '^#[0-9A-Fa-f]{6}$')` |
| icon | VARCHAR(50) | não | |
| is_active | BOOLEAN | não | padrão `true` |
| created_at, updated_at | TIMESTAMPTZ | não | |

UQ `(tenant_id, id)` · UQ `(tenant_id, category_type, lower(name))`.

### 3.4 Movimentações e lançamentos previstos

#### `transactions`

Movimentação efetiva de dinheiro. Com a abordagem B, **uma quitação (pagamento ou recebimento) é uma transação** com alocações.

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| transaction_type | VARCHAR(30) | não | `INCOME`, `EXPENSE`, `TRANSFER`, `OPENING_BALANCE` (saldo inicial) |
| status | VARCHAR(30) | não | `POSTED`, `CANCELED`; padrão `POSTED` |
| financial_account_id | UUID | não | FK composta `financial_accounts`; conta de entrada (INCOME) ou de saída (EXPENSE/TRANSFER) |
| destination_account_id | UUID | sim | FK composta `financial_accounts`; só em TRANSFER |
| category_id | UUID | sim | FK composta `categories` |
| amount | NUMERIC(15,2) | não | `> 0`; no saldo inicial, qualquer valor (zero ou negativo também) |
| transaction_date | DATE | não | |
| description | VARCHAR(255) | não | |
| payment_method | VARCHAR(30) | sim | `PIX`, `BOLETO`, `DEBIT_CARD`, `CREDIT_CARD`, `CASH`, `BANK_TRANSFER`, `AUTO_DEBIT`, `OTHER` |
| notes | VARCHAR(1000) | sim | |
| import_fingerprint | CHAR(64) | sim | criada na fase 7; ver [RN-54](business-rules.md#importação-fase-7) |
| created_by | UUID | não | FK `users` |
| canceled_at | TIMESTAMPTZ | sim | |
| canceled_by | UUID | sim | FK `users` |
| cancel_reason | VARCHAR(255) | sim | |
| created_at, updated_at | TIMESTAMPTZ | não | |

Restrições:

```sql
CHECK ((transaction_type = 'TRANSFER') = (destination_account_id IS NOT NULL))
CHECK (destination_account_id IS NULL OR destination_account_id <> financial_account_id)
CHECK (transaction_type <> 'TRANSFER' OR category_id IS NULL)
CHECK ((status = 'CANCELED') = (canceled_at IS NOT NULL))
CHECK (status <> 'CANCELED' OR (canceled_by IS NOT NULL AND cancel_reason IS NOT NULL))
CHECK (amount > 0 OR transaction_type = 'OPENING_BALANCE')
CHECK (transaction_type <> 'OPENING_BALANCE' OR (category_id IS NULL AND payment_method IS NULL))
```

UQ `(tenant_id, id)` · UQ parcial `(tenant_id, financial_account_id) WHERE transaction_type = 'OPENING_BALANCE' AND status = 'POSTED'` (um saldo inicial não cancelado por conta) · UQ parcial `(tenant_id, import_fingerprint) WHERE import_fingerprint IS NOT NULL` (o fingerprint já inclui a conta do extrato, que numa transferência de entrada é o destino, não a origem).

Índices: `(tenant_id, transaction_date DESC)`, `(tenant_id, financial_account_id, transaction_date)`, `(tenant_id, destination_account_id) WHERE destination_account_id IS NOT NULL`, `(tenant_id, category_id)`.

#### `scheduled_entries`

Valor com data prevista que ainda vai sair (a pagar, `OUT`) ou entrar (a receber, `IN`). Cadastrar um lançamento previsto **não** movimenta saldo.

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| direction | VARCHAR(10) | não | `OUT` (a pagar), `IN` (a receber); nunca muda |
| source_type | VARCHAR(30) | não | `MANUAL`, `RECURRENCE`, `INSTALLMENT` (+ `INVOICE` na fase 5) |
| status | VARCHAR(30) | não | `PENDING`, `PARTIALLY_PAID`, `PAID`, `CANCELED`; padrão `PENDING`. `OVERDUE` **não** é gravado ([RN-12](business-rules.md#lançamentos-previstos-a-pagar-e-a-receber)) |
| description | VARCHAR(255) | não | |
| amount | NUMERIC(15,2) | não | `> 0` |
| issue_date | DATE | sim | data de emissão |
| due_date | DATE | não | |
| category_id | UUID | sim | FK composta `categories`, do tipo da direção (RN-18); nulo apenas quando `source_type = 'INVOICE'` |
| financial_account_id | UUID | sim | FK composta `financial_accounts`; conta prevista para a quitação |
| recurrence_rule_id | UUID | sim | FK composta `recurrence_rules` (fase 4) |
| recurrence_date | DATE | sim | data da ocorrência na regra (fase 4) |
| installment_id | UUID | sim | FK composta `installments`; UQ (fase 4) |
| invoice_id | UUID | sim | FK composta `invoices`; UQ (fase 5) |
| notes | VARCHAR(1000) | sim | |
| created_by | UUID | não | FK `users` |
| canceled_at | TIMESTAMPTZ | sim | |
| cancel_reason | VARCHAR(255) | sim | |
| created_at, updated_at | TIMESTAMPTZ | não | |

Restrições (cada uma entra junto com as colunas que menciona):

```sql
CHECK ((status = 'CANCELED') = (canceled_at IS NOT NULL))
CHECK ((source_type = 'RECURRENCE') = (recurrence_rule_id IS NOT NULL AND recurrence_date IS NOT NULL))
CHECK ((source_type = 'INSTALLMENT') = (installment_id IS NOT NULL))
CHECK ((source_type = 'INVOICE') = (invoice_id IS NOT NULL))
CHECK ((source_type = 'INVOICE') = (category_id IS NULL))
CHECK (source_type NOT IN ('INSTALLMENT', 'INVOICE') OR direction = 'OUT')
```

UQ `(tenant_id, id)` · UQ parcial `(recurrence_rule_id, recurrence_date) WHERE recurrence_rule_id IS NOT NULL` (impede gerar duas vezes a mesma ocorrência).

Índices: `(tenant_id, due_date) WHERE status IN ('PENDING', 'PARTIALLY_PAID')`, `(tenant_id, direction, status, due_date)`, `(tenant_id, category_id)`.

#### `payment_allocations`

Liga uma quitação (transação) aos lançamentos previstos que ela quita. **Imutável**: o papel da aplicação só tem `SELECT` e `INSERT`.

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| transaction_id | UUID | não | FK composta `transactions` |
| scheduled_entry_id | UUID | não | FK composta `scheduled_entries` |
| amount | NUMERIC(15,2) | não | `> 0`; principal do lançamento quitado por esta alocação |
| interest_amount | NUMERIC(15,2) | não | `>= 0`; padrão `0`; juros e multa pagos ou recebidos |
| discount_amount | NUMERIC(15,2) | não | `>= 0`; padrão `0`; `CHECK (discount_amount < amount)` — desconto de 100% não é pagamento, é cancelamento (RN-13) |
| created_at | TIMESTAMPTZ | não | |

UQ `(transaction_id, scheduled_entry_id)` · índice `(tenant_id, scheduled_entry_id)`.

Valor em dinheiro da alocação = `amount + interest_amount - discount_amount`. Regras de soma em [RN-15](business-rules.md#lançamentos-previstos-a-pagar-e-a-receber).

### 3.5 Recorrências e parcelamentos (fase 4)

#### `recurrence_rules`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| direction | VARCHAR(10) | não | `OUT`, `IN`; nunca muda |
| description | VARCHAR(255) | não | |
| amount | NUMERIC(15,2) | não | `> 0` |
| category_id | UUID | não | FK composta `categories`, do tipo da direção |
| financial_account_id | UUID | sim | FK composta `financial_accounts`; conta prevista |
| frequency | VARCHAR(30) | não | `DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY` |
| interval_count | INTEGER | não | padrão `1`; `> 0` (2 + MONTHLY = bimestral) |
| start_date | DATE | não | primeira ocorrência; define o dia de referência |
| end_date | DATE | sim | `CHECK (end_date IS NULL OR end_date >= start_date)` |
| next_occurrence | DATE | sim | próxima data ainda não gerada; nula quando a regra terminou |
| is_active | BOOLEAN | não | padrão `true` |
| created_by | UUID | não | FK `users` |
| created_at, updated_at | TIMESTAMPTZ | não | |

UQ `(tenant_id, id)` · índice `(tenant_id, next_occurrence) WHERE is_active`.

#### `installment_plans`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| source_type | VARCHAR(30) | não | `MANUAL` (boleto/carnê) no MVP; `CREDIT_CARD` e `LOAN` nas fases correspondentes |
| description | VARCHAR(255) | não | |
| total_amount | NUMERIC(15,2) | não | `> 0`; igual à soma das parcelas |
| installment_count | INTEGER | não | `BETWEEN 1 AND 480` |
| first_due_date | DATE | não | |
| category_id | UUID | sim | FK composta `categories`; obrigatória para `MANUAL` e `LOAN` |
| financial_account_id | UUID | sim | FK composta `financial_accounts`; conta prevista |
| transaction_id | UUID | sim | FK composta `transactions`; UQ; compra no cartão (fase 5) |
| loan_contract_id | UUID | sim | FK composta `loan_contracts`; UQ (fase de empréstimos) |
| status | VARCHAR(30) | não | `ACTIVE`, `CANCELED`; padrão `ACTIVE` |
| canceled_at | TIMESTAMPTZ | sim | |
| cancel_reason | VARCHAR(255) | sim | obrigatório ao cancelar |
| created_by | UUID | não | FK `users` |
| created_at, updated_at | TIMESTAMPTZ | não | |

UQ `(tenant_id, id)` · `CHECK (source_type <> 'MANUAL' OR category_id IS NOT NULL)` · `CHECK ((status = 'CANCELED') = (canceled_at IS NOT NULL))`.

#### `installments`

**Cronograma original e imutável** do parcelamento: o que foi contratado. O valor e o vencimento **vigentes** de cada parcela ficam no lançamento previsto (`scheduled_entries`) gerado, que pode ser editada (renegociação, mudança de data). `total_amount` do plano é a soma do cronograma original. O papel da aplicação tem apenas `SELECT` e `INSERT` nesta tabela.

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| installment_plan_id | UUID | não | FK composta `installment_plans` |
| number | INTEGER | não | `>= 1` |
| amount | NUMERIC(15,2) | não | `> 0` |
| due_date | DATE | não | |
| principal_amount | NUMERIC(15,2) | sim | amortização (empréstimos, quando informada) |
| interest_amount | NUMERIC(15,2) | sim | juros (empréstimos, quando informados) |
| created_at | TIMESTAMPTZ | não | |

UQ `(tenant_id, id)` · UQ `(installment_plan_id, number)`.

### 3.6 Importação (fase 7)

#### `import_batches`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| financial_account_id | UUID | não | FK composta `financial_accounts`; conta do extrato |
| file_name | VARCHAR(255) | não | |
| file_type | VARCHAR(30) | não | `CSV`, `XLSX` |
| file_sha256 | CHAR(64) | não | |
| status | VARCHAR(30) | não | `PROCESSING`, `READY`, `CONFIRMED`, `CANCELED`, `FAILED` |
| column_mapping | JSONB | sim | os cabeçalhos lidos (`headers`) e o mapeamento usado (`hasHeader`, `dateColumn`, `descriptionColumn`, `amountColumn`, `debitColumn`, `creditColumn`) |
| total_rows | INTEGER | não | padrão `0` |
| valid_rows | INTEGER | não | padrão `0` |
| invalid_rows | INTEGER | não | padrão `0` |
| duplicate_rows | INTEGER | não | padrão `0` |
| error_message | VARCHAR(1000) | sim | falha geral do arquivo |
| created_by | UUID | não | FK `users` |
| confirmed_at | TIMESTAMPTZ | sim | |
| created_at, updated_at | TIMESTAMPTZ | não | |

UQ `(tenant_id, id)` · UQ parcial `(tenant_id, financial_account_id, file_sha256) WHERE status IN ('PROCESSING', 'READY', 'CONFIRMED')`.

#### `import_rows`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| import_batch_id | UUID | não | FK composta `import_batches` |
| row_number | INTEGER | não | linha no arquivo |
| raw_data | JSONB | não | conteúdo original da linha, uma lista com o texto de cada célula |
| transaction_date | DATE | sim | valor interpretado |
| description | VARCHAR(255) | sim | valor interpretado |
| amount | NUMERIC(15,2) | sim | valor interpretado, sempre positivo |
| direction | VARCHAR(10) | sim | `IN` (crédito no extrato) ou `OUT` (débito); interpretado do arquivo |
| row_type | VARCHAR(30) | sim | `INCOME`, `EXPENSE`, `TRANSFER`, `SETTLEMENT`; sugerido pela direção, ajustável na revisão ([RN-52a](business-rules.md#importação-fase-7)) |
| category_id | UUID | sim | FK composta `categories`; para `INCOME`/`EXPENSE` |
| counterpart_account_id | UUID | sim | FK composta `financial_accounts`; para `TRANSFER`: a outra conta própria |
| scheduled_entry_id | UUID | sim | FK composta `scheduled_entries`; para `SETTLEMENT`: o lançamento previsto quitado (mesma direção) |
| fingerprint | CHAR(64) | sim | |
| status | VARCHAR(30) | não | `PENDING` (lida, à espera do mapeamento), `VALID`, `INVALID`, `DUPLICATE`, `IGNORED`, `IMPORTED` |
| possible_duplicate | BOOLEAN | não | padrão `false`; coincide em data e valor com uma movimentação da mesma conta ([RN-55](business-rules.md#importação-fase-7)) |
| errors | JSONB | sim | lista de mensagens de validação |
| transaction_id | UUID | sim | FK composta `transactions`; UQ; preenchida ao confirmar |
| created_at, updated_at | TIMESTAMPTZ | não | |

UQ `(tenant_id, id)` · UQ `(import_batch_id, row_number)`.

Na revisão a linha pode ficar incompleta (transferência sem a outra conta, despesa sem categoria): quem exige o que cada tipo pede é a confirmação (RN-56). O banco garante que nada sobra fora do tipo.

```sql
CHECK (row_type IS NULL OR direction IS NOT NULL)
CHECK (row_type IS DISTINCT FROM 'INCOME'   OR direction = 'IN')
CHECK (row_type IS DISTINCT FROM 'EXPENSE'  OR direction = 'OUT')
CHECK (counterpart_account_id IS NULL OR row_type IS NOT DISTINCT FROM 'TRANSFER')
CHECK (scheduled_entry_id IS NULL OR row_type IS NOT DISTINCT FROM 'SETTLEMENT')
CHECK (category_id IS NULL OR row_type IN ('INCOME', 'EXPENSE'))
CHECK ((status = 'IMPORTED') = (transaction_id IS NOT NULL))
```

### 3.7 Auditoria (fase 0)

#### `audit_logs`

Somente inserção: o papel da aplicação tem apenas `SELECT` e `INSERT`.

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| user_id | UUID | sim | FK `users` (nulo em ações de jobs) |
| action | VARCHAR(50) | não | ex.: `TRANSACTION_CREATED`, `ENTRY_SETTLED`, `TRANSACTION_CANCELED` |
| entity_type | VARCHAR(50) | não | ex.: `TRANSACTION`, `SCHEDULED_ENTRY` |
| entity_id | UUID | sim | |
| changes | JSONB | sim | `{"before": {...}, "after": {...}}` |
| created_at | TIMESTAMPTZ | não | |

Índice `(tenant_id, entity_type, entity_id)`, `(tenant_id, created_at DESC)`.

### 3.8 Cartões de crédito (fase 5)

#### `credit_cards`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| financial_account_id | UUID | não | FK composta `financial_accounts`; UQ; a conta deve ser `CREDIT_CARD` |
| brand | VARCHAR(30) | não | `VISA`, `MASTERCARD`, `ELO`, `AMEX`, `HIPERCARD`, `OTHER` |
| credit_limit | NUMERIC(15,2) | não | `>= 0` |
| closing_day | SMALLINT | não | `BETWEEN 1 AND 31` |
| due_day | SMALLINT | não | `BETWEEN 1 AND 31` |
| created_at, updated_at | TIMESTAMPTZ | não | |

O nome do cartão é o nome da conta. Nenhum número de cartão é armazenado.

> O cartão não tem `is_active`: arquivar e reativar são os da conta (`financial_accounts.is_active`), e duas colunas com a mesma informação poderiam divergir (decisão da fase 5).

#### `invoices`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| credit_card_id | UUID | não | FK composta `credit_cards` |
| reference_month | DATE | não | sempre dia 1: `CHECK (EXTRACT(DAY FROM reference_month) = 1)` |
| closing_date | DATE | não | |
| due_date | DATE | não | |
| total_amount | NUMERIC(15,2) | não | `>= 0`; soma dos itens cujas compras estão `POSTED`, mantida pela aplicação na mesma transação de banco |
| created_at, updated_at | TIMESTAMPTZ | não | |

UQ `(tenant_id, id)` · UQ `(credit_card_id, reference_month)`.

Aberta ou fechada é calculado pela data de fechamento ([RN-99](business-rules.md#cartões-de-crédito-fase-5--básico)); a situação de pagamento fica no lançamento previsto da fatura.

#### `invoice_items`

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| invoice_id | UUID | não | FK composta `invoices` |
| transaction_id | UUID | sim | FK composta `transactions` (a compra, o estorno ou o encargo); nulo só em `CARRYOVER` |
| installment_id | UUID | sim | FK composta `installments`; UQ; só em `PURCHASE` |
| item_kind | VARCHAR(20) | não | `PURCHASE`, `REFUND`, `CHARGE` ou `CARRYOVER` (fase 9; padrão `PURCHASE`) |
| related_invoice_id | UUID | sim | FK composta `invoices`; obrigatório e só no `CARRYOVER` (a outra fatura do par) |
| amount | NUMERIC(15,2) | não | `> 0` em `PURCHASE` e `CHARGE`; `< 0` em `REFUND`; `≠ 0` em `CARRYOVER` |
| created_at | TIMESTAMPTZ | não | |

UQ parcial `(transaction_id) WHERE installment_id IS NULL`. Itens nunca são apagados: quando a movimentação é cancelada, deixam de contar no total da fatura; o `CARRYOVER` conta sempre. O papel da aplicação tem apenas `SELECT` e `INSERT`.

**Fase 9 (V14, §10.12):** `invoices.total_amount` pode ser negativo (crédito, RN-112). `transactions` aceita `REFUND`, com `refunded_transaction_id` (FK composta para a compra), obrigatório e só no estorno, e categoria obrigatória.

### 3.9 Pós-MVP (modelagem prevista; detalhes revistos na fase de cada módulo)

#### `loan_contracts` (fase 10, V15, §10.13)

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | |
| name | VARCHAR(100) | não | |
| lender | VARCHAR(100) | sim | credor |
| principal_amount | NUMERIC(15,2) | não | `> 0`; o valor recebido |
| amortization_system | VARCHAR(20) | não | `PRICE`, `SAC`, `FIXED` |
| interest_rate | NUMERIC(10,6) | sim | taxa **mensal** em fração (`0.014900` = 1,49% a.m.); obrigatória em Price e SAC, nula em `FIXED` |
| installment_amount | NUMERIC(15,2) | sim | `> 0`; só e obrigatório em `FIXED` |
| total_installments | INTEGER | não | 1 a 480 |
| start_date | DATE | não | data do recebimento |
| first_due_date | DATE | não | |
| category_id | UUID | não | FK composta `categories` (despesa) |
| financial_account_id | UUID | sim | FK composta `financial_accounts`; a conta que recebeu |
| disbursement_transaction_id | UUID | sim | FK composta `transactions` (o `LOAN_DISBURSEMENT`); só com conta |
| status | VARCHAR(30) | não | `ACTIVE`, `CANCELED` (quitado é calculado, RN-105) |
| canceled_at, cancel_reason | | sim | juntos, só no cancelado |
| notes | VARCHAR(1000) | sim | |
| created_by | UUID | não | FK `users` |
| created_at, updated_at | TIMESTAMPTZ | não | |

RLS forçado. `installment_plans` ganha `loan_contract_id` (FK composta, UQ) e aceita `source_type = 'LOAN'`, com categoria obrigatória; `installments` ganha `principal_amount` e `interest_amount` (ambos ou nenhum, somando o valor da parcela); `transactions` aceita `LOAN_DISBURSEMENT`, sem categoria.

#### `tenant_invitations` (fase 11, V16, §10.14)

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | FK `tenants` |
| email | VARCHAR(255) | não | já normalizado (minúsculas, sem espaços nas pontas) |
| role | VARCHAR(30) | não | `ADMIN`, `MEMBER` |
| token_hash | CHAR(64) | não | UQ; SHA-256 do token do link (o token não é guardado) |
| status | VARCHAR(30) | não | `PENDING`, `ACCEPTED`, `REVOKED` |
| invited_by | UUID | não | FK `users` |
| expires_at | TIMESTAMPTZ | não | 7 dias depois do envio (ou do reenvio) |
| accepted_by, accepted_at | | sim | juntos, só no aceito |
| created_at, updated_at | TIMESTAMPTZ | não | |

Índice único parcial `(tenant_id, email) WHERE status = 'PENDING'`: no máximo um convite pendente por e-mail e espaço (convidar de novo renova o pendente, RN-120). **Fora do RLS**, como `tenant_members`: o aceite acontece sem espaço ativo, e o serviço confere o papel de quem convida e o e-mail de quem aceita (`RlsCoverageTest` lista as duas exceções).

#### `notifications`, `notification_preferences`, `spending_limits` (fase 12, V17, §10.15)

| Tabela | Colunas e regras |
|---|---|
| `notifications` | `id`, `tenant_id`, `user_id` FK `users`, `notification_type` (`DUE_SOON`, `DUE_TODAY`, `OVERDUE`, `INVOICE_DUE`, `INVOICE_SUMMARY`, `SPENDING_LIMIT`), `title` VARCHAR(150), `body` VARCHAR(1000), `link` VARCHAR(255) (rota do app), `dedupe_key` VARCHAR(150), `read_at`, `emailed_at`, `created_at`. UQ `(tenant_id, user_id, dedupe_key)` (RN-135). O app pode apagar (limpeza dos lidos com mais de 90 dias, RN-137) |
| `notification_preferences` | `id`, `tenant_id`, `user_id`, `due_enabled` (padrão sim), `due_days_before` 0–15 (padrão 3), `invoice_summary_enabled` (sim), `invoice_summary_every_days` 1–30 (3), `spending_enabled` (sim), `email_enabled` (não), `created_at`, `updated_at`. UQ `(tenant_id, user_id)`. Sem linha, valem os padrões (RN-130) |
| `spending_limits` | `id`, `tenant_id`, `category_id` (nulo = total do mês; FK composta `categories`, apagada junto com a categoria), `amount` NUMERIC(15,2) `> 0`, `created_at`, `updated_at`. UQ `NULLS NOT DISTINCT (tenant_id, category_id)`: um total e um por categoria (RN-134). O app pode apagar |

As três com RLS forçado.

#### `subscriptions` (fase 13, V18, §10.16)

| Coluna | Tipo | Nulo | Regras |
|---|---|---|---|
| id | UUID | não | PK |
| tenant_id | UUID | não | UQ: uma assinatura por espaço |
| plan | VARCHAR(20) | não | `FREE`, `PRO` |
| status | VARCHAR(20) | não | `PENDING` (pagamento iniciado), `ACTIVE`, `PAST_DUE`, `CANCELED` |
| provider | VARCHAR(30) | sim | `COURTESY` (Pro sem custo, RN-141) ou `MERCADO_PAGO` |
| provider_subscription_id | VARCHAR(100) | sim | UQ; o id da assinatura no Mercado Pago; obrigatório só com `MERCADO_PAGO` |
| trial_ends_at | TIMESTAMPTZ | sim | o fim do teste em curso quando a pessoa começou a assinar |
| current_period_end | DATE | sim | o próximo pagamento (fim do período pago) |
| canceled_at | TIMESTAMPTZ | sim | |
| created_at, updated_at | TIMESTAMPTZ | não | |

RLS forçado. Sem linha, o espaço está no Pro em teste até `TRIAL_DAYS` dias depois de criado (RN-140). A V18 dá a cada espaço que já existia uma linha `PRO`/`ACTIVE`/`COURTESY` antes de ligar o RLS. Não há tabela `plans`: os dois planos e o preço do Pro ficam no código e na configuração (`PRO_PRICE`, RN-147).

## 4. Row Level Security

### 4.1 Função de contexto

```sql
CREATE FUNCTION app_current_tenant() RETURNS uuid
LANGUAGE sql STABLE AS $$
  SELECT NULLIF(current_setting('app.current_tenant', true), '')::uuid
$$;
```

O `NULLIF` é necessário: depois que um `set_config(..., true)` termina, a variável volta como string vazia (e não nula) naquela conexão, e `''::uuid` geraria erro.

### 4.2 Política aplicada a cada tabela com `tenant_id`

```sql
ALTER TABLE <tabela> ENABLE ROW LEVEL SECURITY;
ALTER TABLE <tabela> FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON <tabela>
  USING (tenant_id = app_current_tenant())
  WITH CHECK (tenant_id = app_current_tenant());
```

**Com RLS:** `categories`, `audit_logs`, `financial_accounts`, `transactions`, `scheduled_entries`, `payment_allocations`, `recurrence_rules`, `installment_plans`, `installments`, `import_batches`, `import_rows`, `credit_cards`, `invoices`, `invoice_items`, `loan_contracts`, `subscriptions`, `notifications`.

**Sem RLS** (protegidas na aplicação; o login precisa lê-las antes de existir um tenant ativo): `users`, `tenants`, `tenant_members`, `refresh_tokens`, `password_reset_tokens`, `default_categories`, `plans`.

### 4.3 Views

Toda view criada sobre tabelas com RLS **deve** usar `WITH (security_invoker = true)`. Sem isso, a view executa com as permissões do dono e pode ignorar o isolamento.

### 4.4 Testes obrigatórios de isolamento (fase 0, ampliados em cada fase)

- Com o contexto do tenant A, nenhuma linha do tenant B aparece em nenhuma tabela com RLS.
- Inserir ou alterar linha com `tenant_id` de outro tenant é recusado.
- Sem contexto definido, as consultas retornam zero linhas.
- Uma conexão reaproveitada pelo pool depois de uma transação do tenant A não enxerga dados de A.
- FK composta impede referenciar registro de outro tenant.

## 5. Permissões do papel da aplicação

| Tabelas | `gestor_app` pode |
|---|---|
| `default_categories`, `plans` | SELECT |
| `audit_logs`, `payment_allocations`, `installments`, `invoice_items` | SELECT, INSERT |
| `refresh_tokens`, `password_reset_tokens` | SELECT, INSERT, UPDATE, DELETE (limpeza de expirados) |
| `financial_accounts`, `categories` | SELECT, INSERT, UPDATE, DELETE (FKs bloqueiam a exclusão de registros em uso) |
| Todas as demais | SELECT, INSERT, UPDATE |

Concedidas nas migrações, com `ALTER DEFAULT PRIVILEGES` na primeira migração. Cada nova tabela ajusta as permissões na própria migração quando fugir do padrão.

## 6. Cálculos derivados (não armazenados)

| Valor | Fórmula |
|---|---|
| Saldo atual da conta | Σ efeitos das transações `POSTED` da conta com `transaction_date >=` a data do saldo inicial `POSTED` dela (sem saldo inicial, todas). Efeito: OPENING_BALANCE + o próprio valor, INCOME +, EXPENSE −, TRANSFER − na origem e + no destino |
| Saldo ao fim de um dia D anterior ao saldo inicial | valor do saldo inicial − Σ efeitos das transações `POSTED` com `D < transaction_date <` data do saldo inicial |
| Valor quitado de um lançamento previsto | Σ `payment_allocations.amount` cujas transações estão `POSTED` |
| Restante de um lançamento previsto | `scheduled_entries.amount` − valor quitado (zero se `CANCELED`) |
| Situação efetiva do lançamento previsto | ver [RN-12](business-rules.md#lançamentos-previstos-a-pagar-e-a-receber) |

Se forem implementados como views, valem as regras de §4.3.
