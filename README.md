# Gestor Pessoal

SaaS de organização, controle e acompanhamento financeiro pessoal: contas a pagar, parcelas, recorrências, saldo real por conta e importação de extratos.

## Documentação

A documentação é a referência central do projeto. Nada é implementado sem estar descrito nela.

- [Arquitetura](docs/architecture.md) — intenção, decisões, segurança, estrutura e fases de entrega
- [Banco de dados](docs/database.md) — DER, tabelas, restrições e isolamento multitenant (RLS)
- [Regras de negócio](docs/business-rules.md) — regras numeradas (`RN-xx`) e enums

## Stack

Java 21 · Spring Boot 4.2 · PostgreSQL 18 · Flyway · React + Vite + TypeScript · PWA · Docker
