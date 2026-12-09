# Fase 7 — Importação de extrato: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Importar o extrato do banco (CSV ou XLSX) em 3 passos (arquivo, colunas, revisão) e criar receitas, despesas, transferências e quitações sem contar o mesmo dinheiro duas vezes.

**Architecture:**
- **Backend:** módulo novo `importing`, com `domain`, `infrastructure`, `application` e `api`. Ele usa só os pacotes `application` de `account`, `category`, `transaction` e `schedule`. Ninguém depende dele, então não há ciclo.
- **Gravação:** a confirmação reaproveita `TransactionService` e `SettlementService` e grava o fingerprint com `TransactionService.markImported`.
- **Leitura dos arquivos:** o CSV tem leitor próprio, e o XLSX usa o fastexcel-reader. A interpretação de datas e valores é pura e testada à parte.
- **Frontend:** o assistente fica em `modules/imports`.

**Tech Stack:** Java 21, Spring Boot 4.2, Flyway (V13), PostgreSQL com RLS, fastexcel-reader 0.19.0; React 19, Vitest e RTL.

**Spec:** `docs/architecture.md` §10.9 e decisões 101–108; `docs/business-rules.md` RN-50 a RN-59; `docs/database.md` §3.4 e §3.6.

## Global Constraints

- **Limites (RN-51):**
  - arquivo de até 5 MB; acima disso, 413 ("Arquivo grande demais");
  - até 5.000 linhas de dados, sem contar o cabeçalho;
  - conta `BANK`, `WALLET` ou `CASH` ativa.
- **Erros de campo:** respondem 400 "Dados inválidos", como no resto da API. A confirmação recusada responde 400, com `errors` de chave `rows[<número da linha>]`.
- **Situações do lote:** `PROCESSING` → `READY` → `CONFIRMED`, ou `CANCELED`.
- **Situações da linha:** `PENDING` → `VALID`, `INVALID`, `DUPLICATE` ou `IGNORED` → `IMPORTED`.
- **Fingerprint (RN-54):** SHA-256 em hexadecimal minúsculo de `contaId|aaaa-MM-dd|valor com 2 casas|direção|descrição normalizada|ocorrência`. A descrição é normalizada assim: sem acentos (NFD sem marcas), minúsculas, espaços colapsados e aparada.
- **Textos em pt-BR**, commits com push, nada no `main`.

## Review Focus

1. **Mesmo extrato importado duas vezes, ou a outra ponta de uma transferência:** nada é criado em dobro. → `ImportFlowTest.reimportMarksDuplicates`, `ImportFlowTest.transferFromOtherStatementIsPossibleDuplicate`
2. **Arquivo malformado** (aspas abertas, coluna faltando, XLSX corrompido, ISO-8859-1): a resposta é uma mensagem clara, nunca 500. → `CsvReaderTest`, `ImportUploadTest.rejectsBrokenXlsx`
3. **Confirmação com uma linha recusada:** nada é gravado (atomicidade). → `ImportConfirmTest.refusedRowRollsBackEverything`
4. **Outro tenant:** não vê nem altera o lote. → `ImportUploadTest.otherTenantGets404`
5. **Edição de importada:** valor, data, tipo e conta ficam travados (RN-59). → `ImportConfirmTest.importedTransactionKeepsItsIdentity`

---

### Task 1: Tabelas (V13) e entidades
- **Create:**
  - `V13__importacao.sql`: `import_batches` e `import_rows` como em database.md §3.6, mais `possible_duplicate` e o estado `PENDING`; `transactions.import_fingerprint char(64)` com UQ parcial `(tenant_id, import_fingerprint)`; RLS forçado; índices em `import_rows (import_batch_id, row_number)`;
  - as entidades `ImportBatch` e `ImportRow` (`raw_data` como `List<String>` em JSONB e `column_mapping` como `Map<String,Object>`) e os repositórios.
- **Modify:** `FinancialTransaction` (`importFingerprint`, `markImported(String)`, `isImported()`) e o pom (fastexcel-reader).
- **Testes:** `ImportTablesTest`.
  - os checks de `row_type` × direção, contrapartida, lançamento e categoria;
  - UQ do arquivo ativo; UQ do fingerprint em `transactions`;
  - situações inválidas recusadas.

### Task 2: Leitura e interpretação (puro)
- **Create:** em `importing/domain`, `CsvReader`, `XlsxReader`, `SheetData(List<List<String>> rows)`, `ValueParser` (`parseDate`, `parseAmount`), `Fingerprints` (`normalize`, `of`) e `ColumnGuess` (sugere o mapeamento pelos cabeçalhos).
- **Testes:**
  - `CsvReaderTest`: `;`, `,` e tabulação; aspas com separador e aspas dobradas dentro; BOM; ISO-8859-1 com "Ação"; linhas vazias ignoradas; aspas sem fechar dão `ImportFileException`;
  - `XlsxReaderTest`: arquivo gerado no teste com o fastexcel (writer, só em teste); data em célula vira `aaaa-MM-dd`; número vira texto sem notação científica;
  - `ValueParserTest`: todos os formatos da §10.9 e os inválidos;
  - `FingerprintsTest`: normalização e o hash conhecido;
  - `ColumnGuessTest`: os cabeçalhos de exemplo do Nubank, do BB e do Itaú.

### Task 3: Envio e mapeamento
- **Create:** `ImportService` (`upload`, `get`, `list`, `map`, `cancel`), `ImportBatchResponse`, `ImportRowResponse`, `ImportMappingCommand`, `ImportException`, `ImportController` e os helpers de sugestão:
  - `CategoryHints`, que usa o `TransactionService` (descrição normalizada → última categoria);
  - `ScheduleService.openEntries`, para sugerir quitação;
  - `TransactionService.possibleDuplicates(accountId, dates)` e `TransactionService.importedFingerprints(Set<String>)`.
- **Modify:** `application.yaml` (multipart de 5 MB) e `ApiExceptionHandler` (413).
- **Testes:**
  - `ImportUploadTest`: CSV ok com a sugestão; repetido 409; conta de cartão 400; arquivo grande 413; formato desconhecido 400; XLSX corrompido 400; outro tenant 404;
  - `ImportMappingTest`: linhas válidas e inválidas com as mensagens; débito e crédito; a sugestão de categoria (histórico e "Outras"); a sugestão de quitação única; possível duplicata ignorada; já importada `DUPLICATE`; remapear refaz as linhas.

### Task 4: Revisão, confirmação e RN-59
- **Create:** `ImportService.updateRow`, `confirm` e `cancel`.
- **Modify:**
  - `TransactionService`: `createImported(userId, command, fingerprint)` e `markImported(transactionId, fingerprint)`;
  - `updateTransaction`, que recusa mudar valor, data, tipo e conta quando é importada;
  - `TransactionResponse.imported`.
- **Testes:**
  - `ImportConfirmTest`: as receitas e despesas criadas com o fingerprint; transferência IN e OUT; quitação parcial e com juros; linha incompleta dá 400 e nada é gravado; reimportar marca `DUPLICATE`; a outra ponta da transferência é possível duplicata; editar importada dá 400 no valor e 200 na descrição; cancelar o lote;
  - `applyToSimilar`.

### Task 5: Frontend — envio e colunas
- **Create:**
  - `services/importApi.ts` e os tipos;
  - em `modules/imports/`: `ImportStartPage` (passo 1), `ImportColumnsPage` (passo 2), `ImportSteps` e `Imports.module.css`;
  - as rotas e o botão "Importar extrato" em Movimentações.
- **Testes:** o envio vai como multipart com a conta; o erro do servidor aparece; as colunas vêm sugeridas; débito e crédito; "Continuar" envia o mapeamento e vai para a revisão.

### Task 6: Frontend — revisão, recibo e lista
- **Create:** `ImportReviewPage`, `ImportRowCard` e `ImportsPage` (anteriores).
- **Modify:** `TransactionFormPage` (importada: campos travados e o aviso).
- **Testes:**
  - os filtros por pílula e as contagens;
  - mudar o tipo pede o que falta;
  - "Ignorar";
  - "Importar N movimentações" confirma e mostra o recibo;
  - os erros por linha da confirmação recusada;
  - a lista de anteriores;
  - a importada com os campos travados.

### Depois
- Capturas em 360 e 1280, claro e escuro.
- Autorrevisão.
- PR #10 com base em `repaginada-visual`.
- Atualizar a prévia na VPS.

## Registro da execução

- **Task 3: Ruling:** os testes de integração do envio e do mapeamento foram escritos antes do código, mas só rodaram depois da implementação. A checagem de mutação confirmou que eles pegam os erros: desligar a possível duplicata e a sugestão de quitação derrubou exatamente os 2 testes correspondentes. Custo se errado: algum outro teste desta task pode passar sem provar nada.
- **Task 3: Ruling:** os enums de `domain` não atravessam módulos (ModuleBoundariesTest). Por isso surgiram `CategoryOption` (tipo em texto), `ImportedMovements.Categorized` e `ImportedMovement` (tipo em texto), e a conta do extrato é conferida com `AccountService.lockForMovement`. Custo se errado: nenhum na regra; são só mais registros de fronteira.
- **Task 4: Ruling:** a restrição de `import_rows` foi relaxada em relação ao database.md: a transferência sem a outra conta e a quitação sem o lançamento podem ficar gravadas na revisão, e a confirmação exige. Sem isso, trocar o tipo na tela daria erro até escolher a conta. Custo se errado: nenhum, porque a confirmação confere linha por linha.
- **Task 6: minor (deferred):** a API aceita trocar a descrição da linha (RN-56), mas a tela de revisão ainda não tem esse campo. A descrição pode ser editada depois, na movimentação importada.
- **Task 6: minor (deferred):** confirmar ao mesmo tempo dois extratos diferentes com a mesma linha faz o segundo esbarrar no UQ do fingerprint e responder 500, em vez de 409.
- **Depois: Ruling:** o `nginx.conf` da prévia (branch `deploy-fase5`) passou de `client_max_body_size 2m` para `6m`, para caber o extrato de 5 MB.
