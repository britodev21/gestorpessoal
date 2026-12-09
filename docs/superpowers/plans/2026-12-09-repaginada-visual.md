# Repaginada visual — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Tema claro e escuro, menu inferior flutuante no celular, visão geral com saldo em destaque, variação do mês e últimas movimentações, e seções em pílulas, seguindo as referências de `docs/imagens-exemplo/referencias-ui/`.

**Architecture:**
- **Só frontend.**
- **Tema:**
  - as cores ficam em variáveis CSS, e o tema escuro troca os valores em `:root[data-theme='dark']`;
  - `services/theme.ts` resolve a preferência (sistema, claro ou escuro) e grava `data-theme` em `<html>`;
  - um script em `index.html` aplica o tema antes da primeira pintura, para não piscar.
- **Navegação:**
  - continua um único `<nav>`. No celular, o CSS transforma o mesmo menu no menu inferior flutuante, com rótulos curtos e o "+";
  - o botão "Mais" abre um menu com Categorias, Tema e Sair;
  - os testes continuam encontrando cada link uma vez só.

**Tech Stack:** React 19 + Vite + TypeScript, CSS Modules, lucide-react, Vitest + RTL, Playwright para as capturas.

**Spec:** `docs/architecture.md` §10.8 e §12 itens 91–95; `docs/imagens-exemplo/referencias-ui/README.md`.

## Global Constraints

- **Tema:**
  - a preferência fica em `localStorage['gestor.tema']`, com os valores `system`, `light` e `dark`; o padrão é `system`;
  - em `system`, o tema segue `prefers-color-scheme` e muda junto com o aparelho;
  - a chave é o grupo de rádio "Tema" com "Sistema", "Claro" e "Escuro".
- **Escuro:**
  - fundo `#0f1412`, superfície `#171d1a`, superfície elevada `#1e2622`, borda `#2a3430`;
  - texto `#e7ede9`, texto secundário `#9aa8a1`;
  - primária `#3fae84`, primária suave `#1d3a2f`, negativa `#e07a5f`, positiva `#4cb886`;
  - as cores dos gráficos são validadas com `validate_palette.js --mode dark`.
- **Menu inferior** (até 768 px):
  - itens "Início", "Movim.", o "+", "A pagar" e "Contas";
  - os nomes acessíveis são os de sempre ("Visão geral", "Movimentações", "A pagar e receber", "Contas"): o rótulo curto fica com `aria-hidden`;
  - o "+" leva a `/movimentacoes/nova?tipo=EXPENSE`, com o nome "Lançar movimentação";
  - "Categorias" fica escondido no celular e aparece no "Mais";
  - alvos de toque com pelo menos 44 px, `padding-bottom: env(safe-area-inset-bottom)` e conteúdo com espaço embaixo.
- **"Mais"** (só no celular):
  - botão "Mais" com `aria-expanded`;
  - o menu tem Categorias, o grupo "Tema" e "Sair";
  - Esc e toque fora fecham, e o foco volta para o botão.
- **Visão geral:**
  - saldo em destaque, com os centavos num `<span>` apagado;
  - linha "Faturas em aberto";
  - ações "Despesa", "Receita", "Transferir" e "Pagar", com os nomes acessíveis "Nova despesa", "Nova receita", "Transferir" e "Pagar" (este leva a `/previstos`);
  - cartões de receitas e de despesas com o selo de variação, "↑ 8% vs nov" ou "↓ 12% vs nov", só quando o mês anterior é diferente de zero. Receita que sobe é positiva e despesa que sobe é negativa (decisão 94);
  - no fluxo, os meses anteriores ficam com 40% de opacidade;
  - "Últimas movimentações": `GET /transactions?size=5`, com ícone da categoria, data e valor com sinal ("+R$" na receita, em verde; "−R$" na despesa; a transferência sem sinal); o link "Ver todas" vai para `/movimentacoes`.
- **Pílulas:** `ScheduleNav` e as abas de direção em `/previstos`.
- **Cartões:** raio de 16 px.
- **Commits:** em pt-BR, com push. Nada no `main`.

## Review Focus

1. **Tema escuro em todas as telas:** nenhuma cor fixa clara sobra em superfície escura. → captura de cada tela no escuro (revisão de telas)
2. **Menu inferior cobrindo conteúdo ou botões de salvar no celular:** o conteúdo tem espaço embaixo. → captura de formulário longo em 360 px
3. **Leitores de tela:** os links do menu mantêm o nome completo, e o "Mais" devolve o foco. → `AppLayout.test.tsx`
4. **Variação com mês anterior zero ou ausente:** sem selo, sem "Infinity%". → `trend.test.ts`
5. **Preferência "sistema" mudando com o aparelho aberto:** o tema acompanha. → `theme.test.ts`

---

### Task 1: Tema claro e escuro
- **Create:** `services/theme.ts` (+ test) e `components/ThemeSwitch.tsx` (+ test).
- **Modify:** `styles/tokens.css` (bloco escuro e as cores fixas que viraram variáveis), `index.html` (script antes da pintura), `main.tsx` (aplica e acompanha a preferência) e os CSS com cor fixa clara.
- **Testes:**
  - `resolvesSystemFromMediaQuery`;
  - `storesPreference`;
  - `followsDeviceWhileSystem` (muda o `matchMedia` e o `data-theme` acompanha);
  - `ignoresStoredJunk`;
  - `ThemeSwitch` marca a opção salva e muda ao clicar.

### Task 2: Navegação (menu inferior, "+", "Mais", ícones no desktop)
- **Modify:** `layouts/AppLayout.tsx` e `.module.css`, com test.
- **Testes:**
  - os links do menu continuam com os nomes completos e o `aria-current` certo;
  - o "Lançar movimentação" leva à despesa nova;
  - "Mais" abre o menu com Categorias, Tema e Sair, Esc fecha e o foco volta;
  - o "Sair" do menu funciona como o do topo.

### Task 3: Visão geral no formato do Wise (pedido do usuário em 09/12, decisões 96–100)
- **Create:** `modules/dashboard/trend.ts` (+ test), `OverviewCards.tsx`, `CategoryDonut.tsx`, `Sparkline.tsx` e `Money.tsx`.
- **Modify:** `pages/HomePage.tsx` (+ test), `FlowChart.tsx` (+ test: destaque do mês atual e balão com o resultado) e `layouts/AppLayout.tsx` (usuário e "Sair" no menu lateral, sem a barra do topo).
- **Remove:** `CategoryBars.tsx` (a rosca substitui as barras).
- **Testes:**
  - `trend.test.ts`: subir de 1000 para 1080 dá "↑ 8%"; anterior zero não dá selo; igual dá "= 0%";
  - `HomePage`: os 6 cartões, cada um como região com o nome; as pílulas 7 e 30 dias; os atrasados; a fatura mais próxima com o "Pagar";
  - `FlowChart`: 2 barras do mês atual em destaque, 10 apagadas, balão "+R$ 4.420" e "−R$ 250".
- **Ruling:** a fatura mais próxima vem do `upcoming` do dashboard (os 5 próximos em aberto), sem mexer no backend. Se ela não estiver entre os 5, o cartão mostra o total e o link "Cartões". Custo se errado: com muitos atrasados, o "Pagar" da fatura some da visão geral, e a pessoa chega à fatura por Contas.

### Task 4: Pílulas e acabamento
- **Modify:** `Schedule.module.css` (`ScheduleNav` e as abas de direção) e `ui.module.css` (raio dos cartões).
- **Teste:** os testes existentes continuam verdes; a revisão é pelas capturas.

### Depois
- Capturas em 360 px e 1280 px, claro e escuro, com a API simulada.
- Autorrevisão.
- PR #9 com base em `fase-6-dashboard-agenda`.
- Atualizar a prévia na VPS.
