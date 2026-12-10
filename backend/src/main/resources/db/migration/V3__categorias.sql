-- Categorias: catálogo padrão da plataforma e categorias de cada tenant (com RLS).
-- Ver docs/database.md §3.2, §3.3 e §4.

CREATE TABLE default_categories (
    id            uuid        PRIMARY KEY DEFAULT uuidv7(),
    name          varchar(60) NOT NULL,
    category_type varchar(30) NOT NULL,
    color         varchar(7)  NOT NULL,
    icon          varchar(50) NOT NULL,
    sort_order    integer     NOT NULL,
    CONSTRAINT default_categories_type_name_key UNIQUE (category_type, name),
    CONSTRAINT default_categories_type_check    CHECK (category_type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT default_categories_color_check   CHECK (color ~ '^#[0-9A-Fa-f]{6}$')
);

INSERT INTO default_categories (name, category_type, color, icon, sort_order) VALUES
    ('Moradia',           'EXPENSE', '#1F5F4A', 'home',           1),
    ('Alimentação',       'EXPENSE', '#D0644A', 'utensils',       2),
    ('Transporte',        'EXPENSE', '#3E7CB1', 'car',            3),
    ('Saúde',             'EXPENSE', '#C2416B', 'heart-pulse',    4),
    ('Educação',          'EXPENSE', '#6A5ACD', 'graduation-cap', 5),
    ('Lazer',             'EXPENSE', '#E0A030', 'party-popper',   6),
    ('Compras',           'EXPENSE', '#8E6C8A', 'shopping-bag',   7),
    ('Contas e serviços', 'EXPENSE', '#4F8A8B', 'receipt',        8),
    ('Impostos e taxas',  'EXPENSE', '#7A6F5A', 'landmark',       9),
    ('Outras despesas',   'EXPENSE', '#8A9490', 'circle-ellipsis', 10),
    ('Salário',           'INCOME',  '#2E7D5B', 'briefcase',      1),
    ('Renda extra',       'INCOME',  '#4AA37C', 'sparkles',       2),
    ('Investimentos',     'INCOME',  '#2F8F9D', 'trending-up',    3),
    ('Outras receitas',   'INCOME',  '#6FA58A', 'circle-plus',    4);

-- Catálogo somente leitura para a aplicação.
REVOKE INSERT, UPDATE ON default_categories FROM ${app_role};

CREATE TABLE categories (
    id            uuid        PRIMARY KEY DEFAULT uuidv7(),
    tenant_id     uuid        NOT NULL REFERENCES tenants (id),
    name          varchar(60) NOT NULL,
    category_type varchar(30) NOT NULL,
    color         varchar(7)  NOT NULL,
    icon          varchar(50) NOT NULL,
    is_active     boolean     NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT categories_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT categories_type_check    CHECK (category_type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT categories_color_check   CHECK (color ~ '^#[0-9A-Fa-f]{6}$')
);

CREATE UNIQUE INDEX categories_tenant_type_name_key ON categories (tenant_id, category_type, lower(name));

ALTER TABLE categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE categories FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON categories
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

-- Exclusão permitida enquanto nada referencia a categoria (RN-02); as FKs impedem o resto.
GRANT DELETE ON categories TO ${app_role};
