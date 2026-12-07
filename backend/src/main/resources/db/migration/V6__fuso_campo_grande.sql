-- Fuso padrão dos espaços: America/Campo_Grande (UTC-4), decisão do usuário em 2026-12-07
-- (docs/architecture.md §10.3). O fuso define o "hoje" do espaço (RN-80).
-- Ainda não há espaços em produção: os que estavam no padrão antigo passam para o novo.

ALTER TABLE tenants ALTER COLUMN timezone SET DEFAULT 'America/Campo_Grande';

UPDATE tenants SET timezone = 'America/Campo_Grande' WHERE timezone = 'America/Sao_Paulo';
