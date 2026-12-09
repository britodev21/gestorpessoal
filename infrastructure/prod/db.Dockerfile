# PostgreSQL 18 com os papéis e o banco do Gestor Pessoal criados na primeira subida (postgres-init.sh).
# Usado quando a VPS constrói direto do GitHub e não tem os arquivos para montar como volume.
FROM postgres:18
COPY --chmod=755 postgres-init.sh /docker-entrypoint-initdb.d/10-gestor.sh
