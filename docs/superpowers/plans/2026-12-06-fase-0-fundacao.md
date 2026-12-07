# Fase 0 — Fundação: Plano de Implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deixar o sistema pronto para receber os módulos financeiros: banco com papéis separados e RLS testado, cadastro/login/refresh/logout/recuperação de senha, tenant criado no cadastro com categorias padrão e um frontend PWA com as telas de autenticação.

**Architecture:** Monólito modular Spring Boot. O contexto do tenant vem do header `X-Tenant-Id`, é validado por um filtro e vira um `ThreadLocal`. Um `JpaTransactionManager` customizado aplica `set_config('app.current_tenant', id, true)` no início de cada transação, e as políticas de RLS do PostgreSQL fazem o isolamento. O frontend React é uma SPA separada que fala só com `/api/v1`.

**Tech Stack:** Java 21, Spring Boot 4.2.0 (Spring 7.1, Security 7.2, Hibernate 7.4, Jackson 3.1, Flyway 12.11, JUnit 6.1), PostgreSQL 18.4, React + Vite + TypeScript, Vitest, vite-plugin-pwa.

**Spec:** `docs/architecture.md`, `docs/database.md`, `docs/business-rules.md` (decisões da fase 0 em `architecture.md` §6, §7, §8, §10 e §10.1; tabelas em `database.md` §3.1, §3.2, §3.3 `categories`, §3.7, §4 e §5; regras RN-60 a RN-63).

## Global Constraints

- Branch `fase-0-fundacao`. **Commit e push a cada passo de commit**. Nada é integrado ao `main`; ao final abre-se um PR.
- Pacote base `tech.brunobrito.gestorpessoal`; módulos `auth`, `user`, `tenant`, `category`, `shared`, cada um com `api/`, `application/`, `domain/`, `infrastructure/` quando houver conteúdo.
- Um módulo usa outro **apenas** pelos serviços de `application/`.
- PK `UUID` v7: no banco `DEFAULT uuidv7()`; nas entidades `@UuidGenerator(style = UuidGenerator.Style.VERSION_7)`.
- A aplicação conecta como `gestor_app` (`NOSUPERUSER NOBYPASSRLS`); o Flyway conecta como `gestor_owner`.
- RLS: `ENABLE` + `FORCE` + política `tenant_isolation` com `app_current_tenant()` em toda tabela com `tenant_id` (`categories`, `audit_logs` nesta fase).
- `set_config('app.current_tenant', :id, true)`: sempre com escopo de transação.
- `spring.jpa.open-in-view=false`; `spring.jpa.hibernate.ddl-auto=validate`.
- API em `/api/v1`, JSON camelCase, erros em Problem Details (RFC 9457) com `title` e `detail` em pt-BR.
- Token de acesso JWT de **15 minutos** (`sub` = id do usuário, sem tenant). Refresh token opaco de **256 bits**, salvo como SHA-256 hex, **30 dias**, rotacionado a cada uso, em cookie `refresh_token` com `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth`.
- Recuperação de senha: token de **1 hora**, uso único, resposta idêntica exista ou não o e-mail; ao redefinir, revoga todos os refresh tokens.
- Senha: mínimo 8 caracteres e no máximo 72 bytes em UTF-8 (limite do bcrypt), com `DelegatingPasswordEncoder`.
- E-mail sempre normalizado com `trim()` + `toLowerCase(Locale.ROOT)` antes de gravar ou buscar (RN-63).
- Testes de integração contra PostgreSQL real (banco `gestorpessoal_test`), nunca H2.
- Frontend: React + Vite + TypeScript, CSS Modules + variáveis CSS, **sem** framework de CSS nem biblioteca de componentes; interface em pt-BR; access token só em memória; tenant ativo em `localStorage` (`gp.tenantId`).
- PWA: cacheia só o app shell; nenhuma resposta de `/api` é cacheada.
- Nenhuma estrutura nova sem estar na documentação: quando um passo cria regra nova, o mesmo commit atualiza `docs/`.

## Review Focus

1. **Duas abas renovando o token ao mesmo tempo** (ou várias requisições recebendo 401 juntas). O usuário espera continuar logado. Teste na Task 4 (janela de tolerância de 30 s no backend) e na Task 9 (renovação única em andamento no frontend).
2. **E-mail com maiúsculas ou espaços** (`"  Ana@Email.com "`). O usuário espera que cadastro, login e recuperação tratem como o mesmo e-mail, e que o duplicado dê 409. Teste na Task 5.
3. **Header `X-Tenant-Id` ausente, malformado ou de outro usuário** em `/api/v1/categories`. O esperado é 400, 400 e 403, nunca 500 nem dados de outro tenant. Teste na Task 8.
4. **Senha longa com acentos** (por exemplo, 40 caracteres "ç", que dão 80 bytes). O esperado é 400 com mensagem clara, não 500 nem truncamento silencioso. Teste na Task 5.
5. **Exceção no meio de uma transação com tenant** seguida de uma requisição sem tenant na mesma conexão. O esperado é que nada vaze. Teste na Task 3.

---

## Mapa de arquivos

```
infrastructure/db/init-roles.sql                     papéis e bancos (dev/test)
backend/pom.xml                                      + spring-boot-starter-mail
backend/src/main/resources/
  application.yaml  application-dev.yaml
  db/migration/V1__base.sql  V2__identidade.sql  V3__categorias.sql  V4__auditoria.sql
backend/src/main/java/tech/brunobrito/gestorpessoal/
  shared/tenant/     TenantContextHolder, TenantDatabaseContext, TenantAwareJpaTransactionManager, TenantContextFilter
  shared/config/     PersistenceConfig, TimeConfig
  shared/web/        ApiExceptionHandler, ApiException (+ subclasses em cada módulo)
  shared/ratelimit/  RateLimiter, RateLimitExceededException
  user/              domain/User, UserStatus · infrastructure/UserRepository · application/UserService, UserView, UserCredentials, EmailAlreadyUsedException · api/MeController
  tenant/            domain/Tenant, TenantMember, TenantStatus, TenantRole, MemberStatus · infrastructure/TenantRepository, TenantMemberRepository · application/TenantService, TenantSummary, TenantMembershipView
  category/          domain/Category, CategoryType · infrastructure/CategoryRepository · application/CategoryService, CategoryResponse · api/CategoryController
  auth/              config/SecurityConfig, AuthProperties · domain/RefreshToken, PasswordResetToken · infrastructure/RefreshTokenRepository, PasswordResetTokenRepository · application/(JwtTokenService, RefreshTokenService, TokenHashing, EmailNormalizer, PasswordPolicy, AuthService, PasswordResetService, PasswordResetNotifier, LogPasswordResetNotifier, SmtpPasswordResetNotifier, exceções) · api/(AuthController, RefreshCookieFactory, DTOs)
backend/src/test/java/tech/brunobrito/gestorpessoal/
  support/           IntegrationTest, TestDatabaseConfig, MutableClock
  ...                um teste por classe de produção relevante (nomes nas tasks)
frontend/                                            Vite React TS
  src/styles/tokens.css  global.css
  src/services/  apiClient.ts  refreshCoordinator.ts  authApi.ts  categoryApi.ts
  src/contexts/  AuthContext.tsx
  src/hooks/     useOnlineStatus.ts
  src/layouts/   AuthLayout.tsx  AppLayout.tsx (+ .module.css)
  src/pages/     LoginPage  RegisterPage  ForgotPasswordPage  ResetPasswordPage  HomePage (+ .module.css)
  src/components/ OfflineBanner  ProtectedRoute  FormField
README.md                                            como rodar
```

---

### Task 1: Banco local, configuração e migração base

**Files:**
- Create: `infrastructure/db/init-roles.sql`
- Create: `backend/src/main/resources/application-dev.yaml`, `backend/src/test/resources/application-test.yaml`
- Modify: `backend/src/main/resources/application.yaml`, `backend/pom.xml`
- Create: `backend/src/main/resources/db/migration/V1__base.sql`
- Create: `backend/src/test/java/.../support/IntegrationTest.java`, `support/TestDatabaseConfig.java`
- Create: `backend/src/test/java/.../shared/DatabaseBaselineTest.java`
- Modify: `backend/src/test/java/.../GestorpessoalApplicationTests.java` (passa a estender `IntegrationTest`)

**Interfaces:**
- Produces: `abstract class IntegrationTest` com `@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Import(TestDatabaseConfig.class)` e campos `protected MockMvcTester mvc`, `protected JdbcTemplate jdbc` (papel `gestor_app`), `protected TransactionTemplate tx`; `TestDatabaseConfig` com bean `FlywayMigrationStrategy` que faz `clean()` e depois `migrate()`.
- Produces: função SQL `app_current_tenant() RETURNS uuid` (`database.md` §4.1).

- [ ] **Step 1: Escrever `init-roles.sql`**

Idempotente (`SELECT ... WHERE NOT EXISTS ... \gexec`). Variáveis psql `owner_password` (padrão `gestor_owner_dev`) e `app_password` (padrão `gestor_app_dev`). Cria `gestor_owner LOGIN` e `gestor_app LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE`, os bancos `gestorpessoal` e `gestorpessoal_test` com `OWNER gestor_owner`, `REVOKE ALL ON DATABASE ... FROM PUBLIC` e `GRANT CONNECT ... TO gestor_app`. Comentário no topo com o comando de uso.

- [ ] **Step 2: Executar o script no PostgreSQL local**

Run: `psql -h localhost -U postgres -w -d postgres -f infrastructure/db/init-roles.sql`, depois rodar de novo (idempotência).
Expected: segunda execução sem erros; `psql -h localhost -U postgres -w -tAc "select rolname, rolsuper, rolbypassrls from pg_roles where rolname like 'gestor_%' order by 1"` → `gestor_app|f|f` e `gestor_owner|f|f`.

- [ ] **Step 3: Configuração**

`application.yaml`: `spring.profiles.default: dev`; `spring.datasource.url: ${DB_URL}`, `username: ${DB_APP_USER}`, `password: ${DB_APP_PASSWORD}`; `spring.flyway.user: ${DB_OWNER_USER}`, `password: ${DB_OWNER_PASSWORD}`, `placeholders.app_role: ${DB_APP_USER}`; `spring.jpa.open-in-view: false`; `spring.jpa.hibernate.ddl-auto: validate`; `spring.mvc.problemdetails.enabled: true`; `app.auth.*` com `jwt-secret: ${JWT_SECRET}`, `access-token-ttl: 15m`, `refresh-token-ttl: 30d`, `refresh-reuse-grace: 30s`, `password-reset-ttl: 1h`, `cookie-secure: true`, `frontend-base-url: ${FRONTEND_BASE_URL}`.
`application-dev.yaml`: valores locais (`jdbc:postgresql://localhost:5432/gestorpessoal`, usuários e senhas do Step 1, `JWT_SECRET` de desenvolvimento em base64 com 32+ bytes, `http://localhost:5173`).
`application-test.yaml`: igual ao dev com banco `gestorpessoal_test`, `spring.flyway.clean-disabled: false` e outro segredo de teste.
`pom.xml`: adicionar `spring-boot-starter-mail` (+ `spring-boot-starter-mail-test` em test).

- [ ] **Step 4: Escrever o teste que falha**

`DatabaseBaselineTest extends IntegrationTest`:
```java
@Test void appRoleIsNotSuperuserNorBypassesRls() {
    var row = jdbc.queryForMap("select current_user as u, rolsuper, rolbypassrls from pg_roles where rolname = current_user");
    assertThat(row).containsEntry("u", "gestor_app").containsEntry("rolsuper", false).containsEntry("rolbypassrls", false);
}
@Test void currentTenantIsNullWithoutContext() {
    assertThat(jdbc.queryForObject("select app_current_tenant()", UUID.class)).isNull();
}
@Test void currentTenantIsNullAfterLocalSettingEnds() {
    tx.executeWithoutResult(s ->
        jdbc.queryForObject("select set_config('app.current_tenant', ?, true)", String.class, UUID.randomUUID().toString()));
    assertThat(jdbc.queryForObject("select app_current_tenant()", UUID.class)).isNull();
}
```

- [ ] **Step 5: Rodar e ver falhar**

Run: `cd backend && ./mvnw -q test -Dtest=DatabaseBaselineTest`
Expected: FAIL, função `app_current_tenant` inexistente.

- [ ] **Step 6: Escrever `V1__base.sql`**

Contém: `GRANT USAGE ON SCHEMA public TO ${app_role}`; `ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE ON TABLES TO ${app_role}`; a função `app_current_tenant()` exatamente como em `database.md` §4.1.

- [ ] **Step 7: Rodar e ver passar**

Run: `./mvnw -q test`
Expected: PASS (`DatabaseBaselineTest` e `GestorpessoalApplicationTests`).

- [ ] **Step 8: Commit e push**

```bash
git add infrastructure backend && git commit -m "feat(db): papéis do banco, configuração e migração base" && git push -u origin fase-0-fundacao
```

---

### Task 2: Tabelas de identidade, categorias e auditoria

**Files:**
- Create: `db/migration/V2__identidade.sql`, `V3__categorias.sql`, `V4__auditoria.sql`
- Create: entidades e repositórios: `user/domain/User.java`, `UserStatus.java`, `user/infrastructure/UserRepository.java`; `tenant/domain/Tenant.java`, `TenantMember.java`, `TenantStatus.java`, `TenantRole.java`, `MemberStatus.java`, `tenant/infrastructure/TenantRepository.java`, `TenantMemberRepository.java`; `category/domain/Category.java`, `CategoryType.java`, `category/infrastructure/CategoryRepository.java`; `auth/domain/RefreshToken.java`, `PasswordResetToken.java`, `auth/infrastructure/RefreshTokenRepository.java`, `PasswordResetTokenRepository.java`
- Test: `backend/src/test/java/.../shared/SchemaTest.java`

**Interfaces:**
- Produces: as entidades acima, mapeando **exatamente** as colunas de `database.md` §3.1 e §3.3 (`categories`). Enums com `@Enumerated(EnumType.STRING)`. Colunas `CHAR(64)` com `@JdbcTypeCode(SqlTypes.CHAR) @Column(length = 64)`. Instantes como `Instant`.
- Produces: `UserRepository.findByEmail(String): Optional<User>`, `existsByEmail(String): boolean`; `TenantMemberRepository.findByUserIdAndStatus(UUID, MemberStatus): List<TenantMember>`, `findByTenantIdAndUserId(UUID, UUID): Optional<TenantMember>`; `CategoryRepository.copyDefaultsToTenant(UUID tenantId): int` (`@Modifying` nativo: `INSERT INTO categories (tenant_id, name, category_type, color, icon) SELECT :tenantId, name, category_type, color, icon FROM default_categories ORDER BY sort_order`); `RefreshTokenRepository.findByTokenHashForUpdate(String): Optional<RefreshToken>` (`@Lock(PESSIMISTIC_WRITE)`), `findByFamilyIdAndRevokedAtIsNull(UUID): List<RefreshToken>`, `findByUserIdAndRevokedAtIsNull(UUID): List<RefreshToken>`; `PasswordResetTokenRepository.findByTokenHash(String): Optional<PasswordResetToken>`.

- [ ] **Step 1: Escrever o teste que falha**

`SchemaTest extends IntegrationTest`:
```java
@Test void defaultCategoriesAreSeeded() {
    assertThat(jdbc.queryForList("select name from default_categories where category_type='EXPENSE' order by sort_order", String.class))
        .containsExactly("Moradia","Alimentação","Transporte","Saúde","Educação","Lazer","Compras","Contas e serviços","Impostos e taxas","Outras despesas");
    assertThat(jdbc.queryForList("select name from default_categories where category_type='INCOME' order by sort_order", String.class))
        .containsExactly("Salário","Renda extra","Investimentos","Outras receitas");
}
@Test void emailMustBeLowercase() {
    assertThatThrownBy(() -> jdbc.update("insert into users (name,email,password_hash) values ('A','Ana@X.com','h')"))
        .isInstanceOf(DataIntegrityViolationException.class);
}
@Test void appRoleCannotWriteDefaultCategories() {
    assertThatThrownBy(() -> jdbc.update("update default_categories set name = name"))
        .hasMessageContaining("permission denied");
}
@Test void appRoleCannotUpdateOrDeleteAuditLogs() {
    assertThatThrownBy(() -> jdbc.update("update audit_logs set action = action")).hasMessageContaining("permission denied");
    assertThatThrownBy(() -> jdbc.update("delete from audit_logs")).hasMessageContaining("permission denied");
}
@Test void categoriesAreInvisibleWithoutTenantContext() {
    assertThat(jdbc.queryForObject("select count(*) from categories", Long.class)).isZero();
}
```

- [ ] **Step 2: Rodar e ver falhar**

Run: `./mvnw -q test -Dtest=SchemaTest`
Expected: FAIL, relação `default_categories` inexistente.

- [ ] **Step 3: Escrever as migrações**

`V2__identidade.sql`: `users`, `tenants`, `tenant_members`, `refresh_tokens`, `password_reset_tokens` conforme `database.md` §3.1 (colunas, CHECKs de enum, UQs, índices). `GRANT DELETE ON refresh_tokens, password_reset_tokens TO ${app_role}`.
`V3__categorias.sql`: `default_categories` com os 14 registros na ordem do teste (cores `#RRGGBB` e ícones à escolha); `REVOKE INSERT, UPDATE ON default_categories FROM ${app_role}`; `categories` conforme §3.3, com `UNIQUE (tenant_id, id)`, unicidade `(tenant_id, category_type, lower(name))`, `ENABLE` + `FORCE ROW LEVEL SECURITY`, política `tenant_isolation` (§4.2) e `GRANT DELETE ON categories TO ${app_role}`.
`V4__auditoria.sql`: `audit_logs` conforme §3.7, com RLS, os dois índices e `REVOKE UPDATE ON audit_logs FROM ${app_role}`.

- [ ] **Step 4: Escrever entidades e repositórios**

Sem setters públicos para `id` e `createdAt`; construtores ou fábricas estáticas com os campos obrigatórios. `updated_at` com `@UpdateTimestamp`.

- [ ] **Step 5: Rodar a suíte inteira**

Run: `./mvnw -q test`
Expected: PASS. A validação `ddl-auto=validate` confirma que as entidades batem com as migrações.

- [ ] **Step 6: Commit e push**

```bash
git add backend && git commit -m "feat(db): tabelas de identidade, categorias e auditoria com RLS" && git push
```

---

### Task 3: Contexto do tenant nas transações

**Files:**
- Create: `shared/tenant/TenantContextHolder.java`, `shared/tenant/TenantDatabaseContext.java`, `shared/tenant/TenantAwareJpaTransactionManager.java`, `shared/config/PersistenceConfig.java`
- Test: `shared/tenant/TenantIsolationTest.java`, `shared/tenant/TenantPooledConnectionTest.java`

**Interfaces:**
- Produces:
  - `final class TenantContextHolder`: `static Optional<UUID> current()`, `static <T> T callInTenant(UUID tenantId, Supplier<T> work)`, `static void runInTenant(UUID tenantId, Runnable work)`, `static void set(UUID)`, `static void clear()`. `callInTenant` restaura o valor anterior no `finally`.
  - `@Component TenantDatabaseContext`: `static void apply(Connection connection, UUID tenantId) throws SQLException` (executa `select set_config('app.current_tenant', ?, true)`) e `void applyToCurrentTransaction(UUID tenantId)` (lança `IllegalStateException` se `TransactionSynchronizationManager.isActualTransactionActive()` for falso; usa a conexão de `DataSourceUtils.getConnection(dataSource)`).
  - `TenantAwareJpaTransactionManager extends JpaTransactionManager`: sobrescreve `doBegin`; depois de `super.doBegin`, se `TenantContextHolder.current()` existir, chama `TenantDatabaseContext.apply` na conexão da transação.
  - `PersistenceConfig`: `@Bean PlatformTransactionManager transactionManager(EntityManagerFactory emf)` que devolve o gerenciador acima.
- Regra de uso, a documentar no Javadoc do holder: o tenant precisa estar no holder **antes** de a transação começar; dentro de uma transação já aberta, use `applyToCurrentTransaction`.

- [ ] **Step 1: Escrever os testes que falham**

`TenantIsolationTest extends IntegrationTest` (usa `TransactionTemplate tx` e insere tenants diretamente em `tenants`, que não tem RLS):
```java
@Test void eachTenantSeesOnlyItsOwnCategories() {
    UUID a = newTenant(), b = newTenant();
    insertCategoryIn(a, "Mercado A"); insertCategoryIn(b, "Mercado B");
    assertThat(namesIn(a)).containsExactly("Mercado A");
    assertThat(namesIn(b)).containsExactly("Mercado B");
}
@Test void writingAnotherTenantsRowIsRejected() {
    UUID a = newTenant(), b = newTenant();
    assertThatThrownBy(() -> TenantContextHolder.runInTenant(b, () -> tx.executeWithoutResult(s ->
        jdbc.update("insert into categories (tenant_id,name,category_type,color,icon) values (?,?,?,?,?)", a, "x", "EXPENSE", "#000000", "tag"))))
        .hasMessageContaining("row-level security");
}
@Test void noContextMeansNoRows() {
    UUID a = newTenant(); insertCategoryIn(a, "Mercado A");
    assertThat(tx.execute(s -> jdbc.queryForObject("select count(*) from categories", Long.class))).isZero();
}
@Test void exceptionInsideTenantTransactionDoesNotLeakContext() {
    UUID a = newTenant(); insertCategoryIn(a, "Mercado A");
    assertThatThrownBy(() -> TenantContextHolder.runInTenant(a, () -> tx.executeWithoutResult(s -> { throw new IllegalStateException("boom"); })));
    assertThat(TenantContextHolder.current()).isEmpty();
    assertThat(tx.execute(s -> jdbc.queryForObject("select count(*) from categories", Long.class))).isZero();
}
@Test void applyToCurrentTransactionRequiresActiveTransaction() {
    assertThatThrownBy(() -> tenantDatabaseContext.applyToCurrentTransaction(UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
}
```
`TenantPooledConnectionTest extends IntegrationTest` com `@TestPropertySource(properties = "spring.datasource.hikari.maximum-pool-size=1")`:
```java
@Test void reusedConnectionDoesNotKeepPreviousTenant() {
    UUID a = newTenant(); insertCategoryIn(a, "Mercado A");
    assertThat(namesIn(a)).hasSize(1);
    assertThat(tx.execute(s -> jdbc.queryForObject("select count(*) from categories", Long.class))).isZero();
}
```
Os helpers `newTenant()`, `insertCategoryIn(UUID, String)` e `namesIn(UUID)` ficam em `IntegrationTest` (usam `TenantContextHolder.runInTenant` + `TransactionTemplate`).

O teste "FK composta impede referenciar registro de outro tenant" (`database.md` §4.4) fica para a fase 2: é a primeira fase com FK entre duas tabelas do tenant (`transactions` → `categories`).

- [ ] **Step 2: Rodar e ver falhar**

Run: `./mvnw -q test -Dtest='Tenant*Test'`
Expected: FAIL, `TenantContextHolder` inexistente (erro de compilação).

- [ ] **Step 3: Implementar as quatro classes da seção Interfaces**

- [ ] **Step 4: Rodar a suíte inteira**

Run: `./mvnw -q test`
Expected: PASS.

- [ ] **Step 5: Commit e push**

```bash
git add backend && git commit -m "feat(tenant): contexto do tenant aplicado a cada transação via RLS" && git push
```

---

### Task 4: Tokens (JWT e refresh com rotação)

**Files:**
- Modify: `docs/architecture.md` §6.1 (janela de tolerância, ver Step 1)
- Create: `auth/config/AuthProperties.java`, `auth/config/SecurityConfig.java` (por enquanto só `JwtEncoder`, `JwtDecoder` e `PasswordEncoder`), `shared/config/TimeConfig.java`
- Create: `auth/application/TokenHashing.java`, `JwtTokenService.java`, `IssuedAccessToken.java`, `RefreshTokenService.java`, `IssuedRefreshToken.java`, `RotationResult.java`, `InvalidRefreshTokenException.java`
- Create: `shared/web/ApiException.java` (base abstrata com `HttpStatus status()`, `String title()`)
- Test: `test/.../support/MutableClock.java` (`extends Clock`, com `advance(Duration)`), `auth/application/RefreshTokenServiceTest.java`, `auth/application/JwtTokenServiceTest.java`
- Modify: `test/.../support/TestDatabaseConfig.java` (`@Bean @Primary MutableClock clock()`; os testes que avançam o relógio o reiniciam num `@AfterEach` de `IntegrationTest`)

**Interfaces:**
- Consumes: `RefreshToken`, `RefreshTokenRepository` (Task 2).
- Produces:
  - `@ConfigurationProperties("app.auth") record AuthProperties(String jwtSecret, Duration accessTokenTtl, Duration refreshTokenTtl, Duration refreshReuseGrace, Duration passwordResetTtl, boolean cookieSecure, String frontendBaseUrl)`. Falha na inicialização se o segredo decodificado tiver menos de 32 bytes.
  - `TimeConfig`: `@Bean Clock clock()` = `Clock.systemUTC()`.
  - `TokenHashing`: `static String newOpaqueToken()` (32 bytes de `SecureRandom`, base64url sem padding) e `static String sha256Hex(String)`.
  - `JwtTokenService.issue(UUID userId): IssuedAccessToken`; `record IssuedAccessToken(String token, long expiresInSeconds)`. HS256, `iss = "gestorpessoal"`, `sub = userId`, `iat`/`exp` pelo `Clock`.
  - `RefreshTokenService`: `IssuedRefreshToken issueNew(UUID userId, String userAgent)`, `RotationResult rotate(String rawToken, String userAgent)`, `void revoke(String rawToken)` (silencioso se não existir), `void revokeAllForUser(UUID userId)`. `record IssuedRefreshToken(UUID id, String rawToken, Instant expiresAt)`, `record RotationResult(UUID userId, IssuedRefreshToken next)`. Todos `@Transactional`.
  - `InvalidRefreshTokenException extends ApiException` → 401, título "Sessão expirada".
- Algoritmo de `rotate` (não é determinado pela assinatura):
  1. Busca por hash com `findByTokenHashForUpdate`; ausente → `InvalidRefreshTokenException`.
  2. Revogado com `replacedById != null` e `revokedAt > agora - refreshReuseGrace` → `InvalidRefreshTokenException` **sem** revogar a família (duas abas ao mesmo tempo).
  3. Revogado em qualquer outro caso → revoga todos os tokens ativos da família e lança `InvalidRefreshTokenException` (possível roubo).
  4. `expiresAt <= agora` → `InvalidRefreshTokenException`.
  5. Senão, emite um novo token na mesma família e marca o atual com `revokedAt = agora` e `replacedById = novo.id`.

- [ ] **Step 1: Atualizar `docs/architecture.md` §6.1**

No item do refresh token, acrescentar: "Reuso de um token rotacionado há menos de **30 segundos** é tratado como corrida entre abas: a resposta é 401, mas a família não é revogada, e o frontend tenta de novo uma vez com o cookie novo. Depois de 30 segundos, o reuso revoga a família."

- [ ] **Step 2: Escrever os testes que falham**

`RefreshTokenServiceTest extends IntegrationTest` (cria um usuário via `jdbc` e usa `MutableClock` como `@Primary` no `TestDatabaseConfig`):
```java
@Test void rotateIssuesNewTokenInSameFamilyAndRevokesOld()
    // next.rawToken() != original; old row revoked_at not null, replaced_by_id = next.id(); same family_id
@Test void reusingRotatedTokenWithinGraceDoesNotRevokeFamily()
    // rotate(t1) -> t2; clock +10s; rotate(t1) throws InvalidRefreshTokenException; rotate(t2.rawToken()) still succeeds
@Test void reusingRotatedTokenAfterGraceRevokesWholeFamily()
    // rotate(t1) -> t2; clock +31s; rotate(t1) throws; rotate(t2.rawToken()) throws too
@Test void expiredTokenIsRejected()
    // issueNew; clock +30d; rotate throws
@Test void unknownTokenIsRejected()
@Test void storedValueIsHashNotRawToken()
    // select token_hash = sha256Hex(raw) and != raw
```
`JwtTokenServiceTest extends IntegrationTest`:
```java
@Test void issuedTokenDecodesWithSubjectAndFifteenMinuteExpiry()
    // jwtDecoder.decode(token).getSubject() == userId.toString(); exp - iat == 900s; expiresInSeconds == 900
```

- [ ] **Step 3: Rodar e ver falhar**

Run: `./mvnw -q test -Dtest='RefreshTokenServiceTest,JwtTokenServiceTest'`
Expected: FAIL (erro de compilação).

- [ ] **Step 4: Implementar as classes da seção Interfaces**

`SecurityConfig` nesta task declara só `JwtEncoder` (`NimbusJwtEncoder` com `ImmutableSecret`), `JwtDecoder` (`NimbusJwtDecoder.withSecretKey(...).macAlgorithm(MacAlgorithm.HS256)`) e `PasswordEncoder` (`PasswordEncoderFactories.createDelegatingPasswordEncoder()`). Enquanto a Task 5 não define a cadeia de filtros, a segurança padrão do Boot continua ativa.

- [ ] **Step 5: Rodar a suíte inteira**

Run: `./mvnw -q test`
Expected: PASS.

- [ ] **Step 6: Commit e push**

```bash
git add backend docs && git commit -m "feat(auth): emissão de JWT e refresh token com rotação e janela entre abas" && git push
```

---

### Task 5: Cadastro e login

**Files:**
- Modify: `docs/architecture.md` §6.1 (limites, ver Step 1)
- Create: `user/application/UserService.java`, `UserView.java`, `UserCredentials.java`, `EmailAlreadyUsedException.java`
- Create: `tenant/application/TenantService.java`, `TenantSummary.java`, `TenantMembershipView.java`
- Create: `category/application/CategoryService.java`
- Create: `auth/application/EmailNormalizer.java`, `PasswordPolicy.java`, `InvalidPasswordException.java`, `InvalidCredentialsException.java`, `AuthService.java`, `AuthResult.java`
- Create: `auth/api/AuthController.java`, `RefreshCookieFactory.java`, `RegisterRequest.java`, `LoginRequest.java`, `AuthResponse.java`
- Create: `shared/ratelimit/RateLimiter.java`, `RateLimitExceededException.java`, `shared/web/ApiExceptionHandler.java`
- Modify: `auth/config/SecurityConfig.java` (cadeia de filtros)
- Test: `auth/api/RegisterAndLoginTest.java`, `shared/ratelimit/RateLimiterTest.java`

**Interfaces:**
- Consumes: Tasks 2 a 4.
- Produces:
  - `UserService`: `UserView createUser(String name, String normalizedEmail, String passwordHash)` (lança `EmailAlreadyUsedException`, que gera 409 "E-mail já cadastrado"; trata também a violação de unicidade do banco), `Optional<UserCredentials> findCredentialsByEmail(String normalizedEmail)`, `UserView getUser(UUID id)`, `void updatePasswordHash(UUID userId, String hash)`, `void recordLogin(UUID userId)`. `record UserView(UUID id, String name, String email)`, `record UserCredentials(UUID id, String name, String passwordHash, UserStatus status)`.
  - `CategoryService`: `int copyDefaultCategories(UUID tenantId)` (exige transação com o tenant aplicado).
  - `TenantService`: `TenantSummary createPersonalTenant(UUID ownerUserId, String ownerName)`, que numa transação já aberta: cria o tenant "Finanças de {primeiro nome}" (primeira palavra de `ownerName`), cria o vínculo `OWNER`/`ACTIVE`, dá `flush`, chama `TenantDatabaseContext.applyToCurrentTransaction(id)` e depois `CategoryService.copyDefaultCategories(id)` (RN-60). `record TenantSummary(UUID id, String name)`, `record TenantMembershipView(UUID tenantId, String name, TenantRole role)`.
  - `EmailNormalizer.normalize(String): String`; `PasswordPolicy.validate(String)` → `InvalidPasswordException` (400) com detalhe "A senha deve ter no mínimo 8 caracteres." ou "A senha é longa demais.".
  - `AuthService`: `AuthResult register(String name, String email, String password, String userAgent)` (`@Transactional`: valida, normaliza, cria usuário e tenant, emite tokens), `AuthResult login(String email, String password, String clientIp, String userAgent)`. Credencial errada, usuário inexistente ou `BLOCKED` → `InvalidCredentialsException` (401 "E-mail ou senha inválidos"). `record AuthResult(UserView user, IssuedAccessToken access, IssuedRefreshToken refresh)`.
  - `RateLimiter` (`@Component`, em memória, janela fixa, usa `Clock`): `void check(String key, int maxAttempts, Duration window)` → `RateLimitExceededException(Duration retryAfter)` (429, header `Retry-After` em segundos, título "Muitas tentativas"). Login: `login:ip:{ip}` 20 a cada 15 min e `login:email:{email}` 10 a cada 15 min.
  - `RefreshCookieFactory`: `ResponseCookie create(IssuedRefreshToken)` e `ResponseCookie clear()`. Nome `refresh_token`; `HttpOnly`, `Secure` = `cookieSecure`, `SameSite=Strict`, `Path=/api/v1/auth`, `Max-Age` = `refreshTokenTtl` (`0` no `clear`).
  - `AuthController`: `POST /api/v1/auth/register` → 201 + `AuthResponse` + cookie; `POST /api/v1/auth/login` → 200 + `AuthResponse` + cookie. `record AuthResponse(String accessToken, String tokenType, long expiresIn, UserView user)` com `tokenType = "Bearer"`. `RegisterRequest(@NotBlank @Size(max=100) name, @NotBlank @Email @Size(max=254) email, @NotBlank password)`; `LoginRequest(@NotBlank email, @NotBlank password)`.
  - `SecurityConfig.securityFilterChain`: stateless, CSRF desligado (o cookie é `SameSite=Strict` e só vale em `/api/v1/auth`), `permitAll` em `/api/v1/auth/**` e `/actuator/health`, `authenticated` no resto, `oauth2ResourceServer(jwt)`.
  - `ApiExceptionHandler extends ResponseEntityExceptionHandler`: `ApiException` → status e título dela, `detail` = mensagem. Erros de Bean Validation → 400 "Dados inválidos" com a propriedade `errors` (`Map<campo, mensagem>`, mensagens em pt-BR). `RateLimitExceededException` acrescenta o `Retry-After`.

- [ ] **Step 1: Atualizar `docs/architecture.md` §6.1**

No item "Limite de tentativas", trocar "mecanismo a critério do implementador" pelos valores: login 20 por IP e 10 por e-mail a cada 15 min; recuperação 10 por IP por hora e 3 por e-mail por hora (o excesso por e-mail é silencioso); limite em memória por instância. No item "Senha", acrescentar "e no máximo 72 bytes em UTF-8".

- [ ] **Step 2: Escrever os testes que falham**

`RegisterAndLoginTest extends IntegrationTest`:
```java
@Test void registerCreatesUserTenantOwnerAndDefaultCategories()
    // POST register {name:"Ana Souza", email:"ana+<uuid>@x.com", password:"segredo123"} -> 201
    // body.accessToken not blank, tokenType "Bearer", expiresIn 900, user.email lowercased
    // cookie refresh_token: httpOnly, secure, path "/api/v1/auth", SameSite=Strict in Set-Cookie header, maxAge 2592000
    // db: tenants.name = "Finanças de Ana"; tenant_members role OWNER status ACTIVE
    // categories of that tenant (runInTenant) count == 14
@Test void emailIsNormalizedAndDuplicateIsRejectedRegardlessOfCase()
    // register "  Bia@Email.com " -> stored "bia@email.com"; register "BIA@email.com" -> 409 title "E-mail já cadastrado"
    // login with "  BIA@EMAIL.COM " + right password -> 200
@Test void shortPasswordIsRejected()                       // "1234567" -> 400, detail mentions "8 caracteres"
@Test void passwordOverSeventyTwoBytesIsRejected()         // "ç".repeat(40) (80 bytes) -> 400 "A senha é longa demais."
@Test void invalidFieldsReturnFieldErrors()                // email "nao-e-email", name "" -> 400, errors has keys "email" and "name"
@Test void loginWithWrongPasswordReturnsGeneric401()       // 401, title "E-mail ou senha inválidos"; unknown email -> identical body
@Test void loginIsRateLimitedPerEmail()                    // 10 wrong attempts ok (401), 11th -> 429 with Retry-After header
@Test void protectedEndpointRequiresToken()                // GET /api/v1/me without token -> 401
```
`RateLimiterTest` (unitário, `MutableClock`): permite `max` tentativas, a seguinte lança exceção com `retryAfter` > 0, e libera de novo depois da janela.

- [ ] **Step 3: Rodar e ver falhar**

Run: `./mvnw -q test -Dtest='RegisterAndLoginTest,RateLimiterTest'`
Expected: FAIL.

- [ ] **Step 4: Implementar as classes da seção Interfaces**

O IP do cliente vem de `request.getRemoteAddr()`. Atrás do nginx, o deploy configura `server.forward-headers-strategy` (fase 8).

- [ ] **Step 5: Rodar a suíte inteira**

Run: `./mvnw -q test`
Expected: PASS.

- [ ] **Step 6: Commit e push**

```bash
git add backend docs && git commit -m "feat(auth): cadastro com criação do tenant e login (RN-60, RN-63)" && git push
```

---

### Task 6: Refresh e logout

**Files:**
- Modify: `auth/application/AuthService.java`, `auth/api/AuthController.java`
- Test: `auth/api/RefreshAndLogoutTest.java`

**Interfaces:**
- Produces: `AuthService.refresh(String rawRefreshToken, String userAgent): AuthResult` e `AuthService.logout(String rawRefreshToken): void`. `POST /api/v1/auth/refresh` lê o cookie `refresh_token` (ausente → 401) e devolve 200 + `AuthResponse` + cookie novo. `POST /api/v1/auth/logout` → 204 + cookie limpo, mesmo sem cookie.

- [ ] **Step 1: Escrever os testes que falham**

```java
@Test void refreshReturnsNewAccessTokenAndRotatesCookie()   // cookie novo != antigo; GET /me com o novo access token -> 200
@Test void refreshWithoutCookieReturns401()
@Test void logoutRevokesTokenAndClearsCookie()              // logout -> 204 e Set-Cookie com Max-Age=0; refresh com o cookie antigo -> 401
@Test void refreshForBlockedUserReturns401()                // update users set status='BLOCKED' via jdbc (owner não é necessário: app tem UPDATE)
```

- [ ] **Step 2: Rodar e ver falhar**

Run: `./mvnw -q test -Dtest=RefreshAndLogoutTest`
Expected: FAIL.

- [ ] **Step 3: Implementar**

- [ ] **Step 4: Rodar a suíte inteira**

Run: `./mvnw -q test`
Expected: PASS.

- [ ] **Step 5: Commit e push**

```bash
git add backend && git commit -m "feat(auth): renovação de sessão e logout" && git push
```

---

### Task 7: Recuperação de senha

**Files:**
- Create: `auth/application/PasswordResetService.java`, `PasswordResetNotifier.java`, `LogPasswordResetNotifier.java`, `SmtpPasswordResetNotifier.java`, `InvalidPasswordResetTokenException.java`, `auth/config/PasswordResetNotifierConfig.java`
- Create: `auth/api/ForgotPasswordRequest.java`, `ResetPasswordRequest.java`
- Modify: `auth/api/AuthController.java`
- Test: `auth/api/PasswordResetTest.java`

**Interfaces:**
- Consumes: `UserService`, `RefreshTokenService.revokeAllForUser`, `RateLimiter`, `PasswordPolicy`.
- Produces:
  - `PasswordResetNotifier.sendResetLink(String email, String name, URI link)`. O link é `{frontendBaseUrl}/redefinir-senha?token={raw}`.
  - `PasswordResetNotifierConfig`: `SmtpPasswordResetNotifier` quando `spring.mail.host` estiver definido (assunto "Redefinição de senha — Gestor Pessoal", corpo em texto simples pt-BR com o link e a validade de 1 hora); caso contrário, `LogPasswordResetNotifier` (registra o link em `INFO`).
  - `PasswordResetService.requestReset(String email, String clientIp)`: limita por IP (429) e por e-mail (excesso silencioso); se o usuário existir e estiver `ACTIVE`, grava o hash do token com validade `passwordResetTtl` e notifica. `PasswordResetService.resetPassword(String rawToken, String newPassword)`: token inexistente, usado ou expirado → `InvalidPasswordResetTokenException` (400 "Link inválido ou expirado"); senão valida a senha, grava o hash, marca `used_at` e chama `revokeAllForUser`.
  - `POST /api/v1/auth/password/forgot` `{email}` → sempre 202 sem corpo. `POST /api/v1/auth/password/reset` `{token, newPassword}` → 204.
- Os testes substituem o notifier por um `@MockitoBean PasswordResetNotifier` para capturar o link.

- [ ] **Step 1: Escrever os testes que falham**

```java
@Test void forgotReturnsSameResponseForUnknownEmail()      // 202 nos dois casos; notifier chamado só para o e-mail existente
@Test void resetChangesPasswordAndRevokesSessions()        // login antigo falha, novo funciona; refresh com cookie anterior -> 401
@Test void resetTokenIsSingleUse()                          // segundo reset com o mesmo token -> 400 "Link inválido ou expirado"
@Test void resetTokenExpiresAfterOneHour()                  // MutableClock +61min -> 400
@Test void forgotEmailLimitIsSilent()                       // 4ª solicitação na hora -> 202, notifier chamado só 3 vezes
```

- [ ] **Step 2: Rodar e ver falhar**

Run: `./mvnw -q test -Dtest=PasswordResetTest`
Expected: FAIL.

- [ ] **Step 3: Implementar**

- [ ] **Step 4: Rodar a suíte inteira**

Run: `./mvnw -q test`
Expected: PASS.

- [ ] **Step 5: Commit e push**

```bash
git add backend && git commit -m "feat(auth): recuperação de senha por e-mail" && git push
```

---

### Task 8: `/me`, tenant da requisição e categorias

**Files:**
- Modify: `docs/architecture.md` §6.2 item 2 (ver Step 1)
- Create: `shared/tenant/TenantContextFilter.java`, `shared/tenant/TenantAccessDeniedException.java`, `shared/tenant/InvalidTenantHeaderException.java`
- Create: `user/api/MeController.java`, `category/api/CategoryController.java`, `category/application/CategoryResponse.java`
- Modify: `tenant/application/TenantService.java`, `category/application/CategoryService.java`, `auth/config/SecurityConfig.java`
- Test: `shared/tenant/TenantRequestIsolationTest.java`, `user/api/MeControllerTest.java`

**Interfaces:**
- Produces:
  - `TenantService.listActiveTenantsForUser(UUID userId): List<TenantMembershipView>` (vínculo e tenant `ACTIVE`, ordenado por nome) e `TenantService.findActiveRole(UUID userId, UUID tenantId): Optional<TenantRole>`.
  - `CategoryService.listCategories(): List<CategoryResponse>` (`@Transactional(readOnly = true)`, ordenado por tipo e nome; o filtro do tenant vem do RLS). `record CategoryResponse(UUID id, String name, CategoryType type, String color, String icon, boolean active)`.
  - `GET /api/v1/me` → `UserView`; `GET /api/v1/me/tenants` → `List<TenantMembershipView>`; `GET /api/v1/categories` → `List<CategoryResponse>`.
  - `TenantContextFilter extends OncePerRequestFilter` (criado com `new` dentro de `SecurityConfig`, **não** é bean, para não ser registrado duas vezes), adicionado com `addFilterAfter(..., BearerTokenAuthenticationFilter.class)`. Vale para `/api/v1/**`, exceto `/api/v1/auth/**`, `/api/v1/me` e `/api/v1/me/**`. Sem autenticação JWT, segue a cadeia sem fazer nada. Header ausente ou que não é UUID → `InvalidTenantHeaderException` (400 "Espaço financeiro não informado" ou "Espaço financeiro inválido"). Sem papel ativo → `TenantAccessDeniedException` (403 "Acesso negado a este espaço financeiro"). Com acesso, usa `TenantContextHolder.set`, segue a cadeia e faz `clear` no `finally`. As exceções são entregues ao `HandlerExceptionResolver` `handlerExceptionResolver`, para saírem no mesmo formato de Problem Details.

- [ ] **Step 1: Atualizar `docs/architecture.md` §6.2 item 2**

Acrescentar: "Header ausente ou que não é UUID → **400**."

- [ ] **Step 2: Escrever os testes que falham**

`TenantRequestIsolationTest extends IntegrationTest` (registra dois usuários pela API):
```java
@Test void userListsOnlyOwnTenantCategories()       // A com o tenant de A -> 14 categorias, todas com ids diferentes das de B
@Test void otherUsersTenantIsForbidden()            // A com X-Tenant-Id de B -> 403 title "Acesso negado a este espaço financeiro"
@Test void missingTenantHeaderIsBadRequest()        // -> 400
@Test void malformedTenantHeaderIsBadRequest()      // "abc" -> 400
@Test void unknownTenantIsForbidden()               // UUID aleatório -> 403
@Test void tenantContextIsClearedAfterRequest()     // depois da requisição, TenantContextHolder.current() vazio na thread do teste (MockMvc roda na mesma thread)
```
`MeControllerTest extends IntegrationTest`:
```java
@Test void meReturnsAuthenticatedUser()             // id, name, email
@Test void myTenantsListsPersonalTenantAsOwner()    // [{tenantId, name:"Finanças de Ana", role:"OWNER"}]
```

- [ ] **Step 3: Rodar e ver falhar**

Run: `./mvnw -q test -Dtest='TenantRequestIsolationTest,MeControllerTest'`
Expected: FAIL.

- [ ] **Step 4: Implementar**

- [ ] **Step 5: Rodar a suíte inteira**

Run: `./mvnw -q test`
Expected: PASS.

- [ ] **Step 6: Commit e push**

```bash
git add backend docs && git commit -m "feat(tenant): tenant da requisição validado por vínculo e rotas /me e /categories" && git push
```

---

### Task 9: Esqueleto do frontend, cliente de API e PWA

**Files:**
- Create: projeto Vite em `frontend/` (`npm create vite@latest . -- --template react-ts`)
- Create: `frontend/src/styles/tokens.css`, `global.css`; `src/services/apiClient.ts`, `refreshCoordinator.ts`, `authApi.ts`, `categoryApi.ts`, `types.ts`; `src/hooks/useOnlineStatus.ts`; `src/components/OfflineBanner.tsx`
- Create: `frontend/public/logo.svg` e os ícones gerados
- Modify: `frontend/vite.config.ts`, `frontend/package.json`, `frontend/index.html` (`lang="pt-BR"`, título "Gestor Pessoal")
- Test: `src/services/apiClient.test.ts`, `src/services/refreshCoordinator.test.ts`

**Interfaces:**
- Produces:
  - `types.ts`: `UserView {id, name, email}`, `AuthResponse {accessToken, tokenType, expiresIn, user}`, `TenantMembership {tenantId, name, role}`, `Category {id, name, type: 'INCOME' | 'EXPENSE', color, icon, active}`, `class ApiError extends Error {status: number; title: string; detail?: string; errors?: Record<string, string>}`.
  - `createRefreshCoordinator(doRefresh: () => Promise<AuthResponse>, retryDelayMs = 500): { refresh(): Promise<AuthResponse> }`. Chamadas simultâneas compartilham a mesma promessa. Um 401 é tentado mais uma vez após `retryDelayMs` (janela entre abas do backend).
  - `createApiClient(deps: { getAccessToken(): string | null; getTenantId(): string | null; refresh(): Promise<string | null>; onSessionExpired(): void; fetchImpl?: typeof fetch }): { request<T>(path: string, init?: RequestInit & { tenant?: boolean }): Promise<T> }`. Prefixo `/api/v1`, `credentials: 'same-origin'`, `Authorization: Bearer`, `X-Tenant-Id` quando `tenant: true`. Num 401, chama `refresh()` uma vez e repete; se falhar, chama `onSessionExpired()` e lança `ApiError`. Respostas de erro viram `ApiError` com os campos do Problem Details. 204 → `undefined`.
  - `authApi.ts`: `register`, `login`, `refresh`, `logout`, `forgotPassword`, `resetPassword`, `getMe`, `getMyTenants`; `categoryApi.ts`: `listCategories`.
  - `useOnlineStatus(): boolean`; `OfflineBanner` mostra "Sem conexão. As alterações ficam bloqueadas até a internet voltar." quando offline.
- Dependências: `react-router` (v7); dev: `vitest`, `@testing-library/react`, `@testing-library/user-event`, `@testing-library/jest-dom`, `jsdom`, `vite-plugin-pwa`, `@vite-pwa/assets-generator`.
- `vite.config.ts`: proxy `/api` → `http://localhost:8080`. `VitePWA({ registerType: 'autoUpdate', manifest: { name: 'Gestor Pessoal', short_name: 'Gestor', lang: 'pt-BR', theme_color: '#1F5F4A', background_color: '#F4F6F3', display: 'standalone', start_url: '/' , icons }, workbox: { navigateFallback: '/index.html', navigateFallbackDenylist: [/^\/api\//], runtimeCaching: [] } })`. `test: { environment: 'jsdom', setupFiles: './src/test/setup.ts' }`.
- `tokens.css` (paleta inspirada em `docs/imagens-exemplo/`): `--color-primary: #1F5F4A`, `--color-primary-strong: #174A3A`, `--color-positive: #2E7D5B`, `--color-negative: #D0644A`, `--color-bg: #F4F6F3`, `--color-surface: #FFFFFF`, `--color-text: #1B2420`, `--color-muted: #5F6B66`, `--color-border: #E2E7E3`, escala de espaçamento de 4 px, raios de 8/12/16 px, fonte do sistema.
- Remover o conteúdo de demonstração do template (`App.css`, logos, contador).

- [ ] **Step 1: Criar o projeto e instalar as dependências**

Run: `cd frontend && npm create vite@latest . -- --template react-ts && npm install && npm install react-router && npm install -D vitest @testing-library/react @testing-library/user-event @testing-library/jest-dom jsdom vite-plugin-pwa @vite-pwa/assets-generator`
Expected: `npm run build` conclui.

- [ ] **Step 2: Escrever os testes que falham**

`apiClient.test.ts`:
```ts
it('sends bearer token and tenant header when tenant is true')
it('does not send tenant header when tenant is false')
it('refreshes once on 401 and retries the request with the new token')
it('calls onSessionExpired and throws ApiError when refresh fails')
it('parses problem details into ApiError with title, detail and errors')
```
`refreshCoordinator.test.ts`:
```ts
it('shares a single in-flight refresh between concurrent callers')   // 3 chamadas -> doRefresh chamado 1 vez
it('retries once after a 401 and succeeds')                           // 1ª rejeita ApiError(401), 2ª resolve; fake timers
it('rejects when the retry also fails')
```

- [ ] **Step 3: Rodar e ver falhar**

Run: `npx vitest run`
Expected: FAIL, módulos inexistentes.

- [ ] **Step 4: Implementar a seção Interfaces, a configuração do Vite/PWA e os ícones**

Ícones: `npx pwa-assets-generator --preset minimal-2023 public/logo.svg`; o `logo.svg` é um quadrado arredondado verde `#1F5F4A` com "G" branco.

- [ ] **Step 5: Rodar os testes, o lint e o build**

Run: `npx vitest run && npm run lint && npm run build`
Expected: testes PASS, lint sem erros, build gera `dist/manifest.webmanifest` e `dist/sw.js`.

- [ ] **Step 6: Commit e push**

```bash
git add frontend && git commit -m "feat(frontend): projeto Vite com cliente de API, renovação de sessão e PWA" && git push
```

---

### Task 10: Telas de autenticação, sessão e página inicial

**Files:**
- Create: `src/contexts/AuthContext.tsx`, `src/components/ProtectedRoute.tsx`, `src/components/FormField.tsx` (+ `.module.css`)
- Create: `src/layouts/AuthLayout.tsx`, `src/layouts/AppLayout.tsx` (+ `.module.css`)
- Create: `src/pages/LoginPage.tsx`, `RegisterPage.tsx`, `ForgotPasswordPage.tsx`, `ResetPasswordPage.tsx`, `HomePage.tsx` (+ `.module.css`)
- Modify: `src/main.tsx`, `src/App.tsx` (rotas)
- Test: `src/pages/RegisterPage.test.tsx`, `src/pages/LoginPage.test.tsx`, `src/contexts/AuthContext.test.tsx`

**Interfaces:**
- Consumes: Task 9.
- Produces:
  - `AuthContext` com `useAuth(): { status: 'loading' | 'authenticated' | 'anonymous'; user: UserView | null; tenants: TenantMembership[]; activeTenant: TenantMembership | null; login(email, password): Promise<void>; register(name, email, password): Promise<void>; logout(): Promise<void>; selectTenant(id: string): void; api: ApiClient }`. Ao montar, tenta `refresh`; com sucesso, carrega `/me` e `/me/tenants`. Tenant ativo: o salvo em `localStorage['gp.tenantId']` se ainda estiver na lista; senão, o primeiro.
  - Rotas: `/entrar`, `/cadastro`, `/esqueci-senha`, `/redefinir-senha` (lê `?token=`) e `/` (protegida, `HomePage`). Rota desconhecida → `/`.
  - `ProtectedRoute`: `loading` → tela de carregamento; `anonymous` → redireciona para `/entrar`.
  - `AppLayout`: menu lateral com "Visão geral" e o nome do espaço financeiro; topo com o nome do usuário e o botão "Sair"; `OfflineBanner`. No celular, o menu vira barra superior.
  - `HomePage`: "Olá, {primeiro nome}" e as categorias do tenant ativo em dois grupos, "Despesas" e "Receitas", com a cor de cada uma. É a prova visual do isolamento.
  - Formulários: validação no cliente (e-mail obrigatório; senha com no mínimo 8 caracteres; confirmação igual à senha no cadastro e na redefinição); mostram `errors[campo]` e o `detail` do `ApiError`; botões desabilitados offline e durante o envio. A tela "esqueci a senha" sempre termina com "Se o e-mail estiver cadastrado, você vai receber um link em instantes."

- [ ] **Step 1: Escrever os testes que falham**

`RegisterPage.test.tsx`:
```tsx
it('shows an error when password has fewer than 8 characters')   // "Use pelo menos 8 caracteres."
it('shows an error when confirmation does not match')             // "As senhas não conferem."
it('shows field errors returned by the API')                      // ApiError 400 errors.email -> mensagem abaixo do campo
```
`LoginPage.test.tsx`:
```tsx
it('shows the API detail on invalid credentials')                 // "E-mail ou senha inválidos"
it('disables submit while offline')
```
`AuthContext.test.tsx`:
```tsx
it('restores the session on mount via refresh and loads tenants')
it('becomes anonymous when refresh fails')
it('keeps the stored tenant when it is still in the list, otherwise picks the first')
```

- [ ] **Step 2: Rodar e ver falhar**

Run: `npx vitest run`
Expected: FAIL.

- [ ] **Step 3: Implementar telas, contexto e layouts**

- [ ] **Step 4: Rodar os testes, o lint e o build**

Run: `npx vitest run && npm run lint && npm run build`
Expected: PASS.

- [ ] **Step 5: Commit e push**

```bash
git add frontend && git commit -m "feat(frontend): telas de cadastro, login e recuperação de senha com sessão persistente" && git push
```

---

### Task 11: Verificação ponta a ponta e instruções de execução

**Files:**
- Modify: `README.md` (seção "Como rodar": pré-requisitos, `init-roles.sql`, backend `./mvnw spring-boot:run`, frontend `npm run dev`, testes)
- Create: `backend/.env.example` (variáveis de produção, sem valores reais)

- [ ] **Step 1: Suítes completas**

Run: `cd backend && ./mvnw -q verify` e `cd frontend && npx vitest run && npm run lint && npm run build`
Expected: tudo verde.

- [ ] **Step 2: Fumaça com a aplicação rodando**

Subir o backend (perfil dev) e, com `curl`: cadastro → 201 com cookie; `/me/tenants` → 1 tenant; `/categories` com o tenant → 14 itens; com um UUID aleatório → 403; `refresh` com o cookie → 200; `logout` → 204; `forgot` → 202 e link no log; `reset` com o link → 204; login com a senha nova → 200.
Subir o frontend (`npm run dev`) e conferir no navegador: cadastro leva à página inicial com as categorias; recarregar mantém a sessão; "Sair" volta para `/entrar`.

- [ ] **Step 3: README e `.env.example`**

- [ ] **Step 4: Commit e push**

```bash
git add README.md backend/.env.example && git commit -m "docs: instruções para rodar a fase 0" && git push
```

- [ ] **Step 5: Abrir o PR da fase 0**

`gh pr create --base docs/design-inicial --head fase-0-fundacao`, com o resumo das tasks, os resultados da verificação e as decisões tomadas durante a implementação. A base é a branch dos documentos, para o diff mostrar só a fase 0. Quando o PR #1 entrar no `main`, o GitHub redireciona a base.
