import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import { ProtectedRoute } from './components/ProtectedRoute'
import { NotificationPreferencesPage } from './modules/notifications/NotificationPreferencesPage'
import { NotificationsPage } from './modules/notifications/NotificationsPage'
import { PlanPage } from './modules/plans/PlanPage'
import { InvitationPage } from './modules/sharing/InvitationPage'
import { SharePage } from './modules/sharing/SharePage'
import { AuthProvider } from './contexts/AuthContext'
import { AppLayout } from './layouts/AppLayout'
import { ForgotPasswordPage } from './pages/ForgotPasswordPage'
import { AccountFormPage } from './modules/accounts/AccountFormPage'
import { AccountsPage } from './modules/accounts/AccountsPage'
import { CreditCardFormPage } from './modules/cards/CreditCardFormPage'
import { CreditCardPage } from './modules/cards/CreditCardPage'
import { CarryOverPage, ChargePage } from './modules/cards/InvoiceActionPages'
import { InvoicePage } from './modules/cards/InvoicePage'
import { CategoriesPage } from './modules/categories/CategoriesPage'
import { CategoryFormPage } from './modules/categories/CategoryFormPage'
import { AgendaPage } from './modules/schedule/AgendaPage'
import { InstallmentPlanFormPage } from './modules/schedule/InstallmentPlanFormPage'
import { InstallmentPlanPage } from './modules/schedule/InstallmentPlanPage'
import { InstallmentPlansPage } from './modules/schedule/InstallmentPlansPage'
import { RecurrenceFormPage } from './modules/schedule/RecurrenceFormPage'
import { RecurrencesPage } from './modules/schedule/RecurrencesPage'
import { ScheduledEntriesPage } from './modules/schedule/ScheduledEntriesPage'
import { ScheduledEntryFormPage } from './modules/schedule/ScheduledEntryFormPage'
import { SettlementPage } from './modules/schedule/SettlementPage'
import { LoanFormPage } from './modules/loans/LoanFormPage'
import { LoanPage } from './modules/loans/LoanPage'
import { LoansPage } from './modules/loans/LoansPage'
import { RefundPage } from './modules/transactions/RefundPage'
import { TransactionFormPage } from './modules/transactions/TransactionFormPage'
import { SummaryPage } from './modules/summary/SummaryPage'
import { TransactionsPage } from './modules/transactions/TransactionsPage'
import { ImportColumnsPage } from './modules/imports/ImportColumnsPage'
import { ImportReviewPage } from './modules/imports/ImportReviewPage'
import { ImportStartPage } from './modules/imports/ImportStartPage'
import { ImportsPage } from './modules/imports/ImportsPage'
import { HomePage } from './pages/HomePage'
import { LoginPage } from './pages/LoginPage'
import { RegisterPage } from './pages/RegisterPage'
import { ResetPasswordPage } from './pages/ResetPasswordPage'

/** Rotas da aplicação, sem o roteador e a sessão (os testes usam MemoryRouter). */
export function AppRoutes() {
  return (
    <Routes>
      <Route path="/entrar" element={<LoginPage />} />
      <Route path="/cadastro" element={<RegisterPage />} />
      <Route path="/esqueci-senha" element={<ForgotPasswordPage />} />
      <Route path="/redefinir-senha" element={<ResetPasswordPage />} />
      <Route element={<ProtectedRoute />}>
        <Route element={<AppLayout />}>
          <Route index element={<HomePage />} />
          <Route path="movimentacoes" element={<TransactionsPage />} />
          <Route path="movimentacoes/importar" element={<ImportStartPage />} />
          <Route path="movimentacoes/importacoes" element={<ImportsPage />} />
          <Route path="movimentacoes/importar/:id" element={<ImportReviewPage />} />
          <Route path="movimentacoes/importar/:id/colunas" element={<ImportColumnsPage />} />
          <Route path="movimentacoes/nova" element={<TransactionFormPage />} />
          <Route path="movimentacoes/:id" element={<TransactionFormPage />} />
          <Route path="movimentacoes/:id/estornar" element={<RefundPage />} />
          <Route path="previstos" element={<ScheduledEntriesPage />} />
          <Route path="previstos/novo" element={<ScheduledEntryFormPage />} />
          <Route path="previstos/quitar" element={<SettlementPage />} />
          <Route path="previstos/recorrencias" element={<RecurrencesPage />} />
          <Route path="previstos/recorrencias/nova" element={<RecurrenceFormPage />} />
          <Route path="previstos/recorrencias/:id" element={<RecurrenceFormPage />} />
          <Route path="previstos/parcelamentos" element={<InstallmentPlansPage />} />
          <Route path="previstos/parcelamentos/novo" element={<InstallmentPlanFormPage />} />
          <Route path="previstos/parcelamentos/:id" element={<InstallmentPlanPage />} />
          <Route path="previstos/emprestimos" element={<LoansPage />} />
          <Route path="previstos/emprestimos/novo" element={<LoanFormPage />} />
          <Route path="previstos/emprestimos/:id" element={<LoanPage />} />
          <Route path="previstos/agenda" element={<AgendaPage />} />
          <Route path="previstos/:id" element={<ScheduledEntryFormPage />} />
          <Route path="contas" element={<AccountsPage />} />
          <Route path="resumo" element={<SummaryPage />} />
          <Route path="contas/nova" element={<AccountFormPage />} />
          <Route path="contas/:id" element={<AccountFormPage />} />
          <Route path="cartoes/novo" element={<CreditCardFormPage />} />
          <Route path="cartoes/:id" element={<CreditCardPage />} />
          <Route path="cartoes/:id/editar" element={<CreditCardFormPage />} />
          <Route path="cartoes/:id/faturas/:mes" element={<InvoicePage />} />
          <Route path="cartoes/:id/faturas/:mes/encargo" element={<ChargePage />} />
          <Route path="cartoes/:id/faturas/:mes/levar-saldo" element={<CarryOverPage />} />
          <Route path="compartilhar" element={<SharePage />} />
          <Route path="notificacoes" element={<NotificationsPage />} />
          <Route path="plano" element={<PlanPage />} />
          <Route path="notificacoes/preferencias" element={<NotificationPreferencesPage />} />
          <Route path="convites/:token" element={<InvitationPage />} />
          <Route path="categorias" element={<CategoriesPage />} />
          <Route path="categorias/nova" element={<CategoryFormPage />} />
          <Route path="categorias/:id" element={<CategoryFormPage />} />
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <AppRoutes />
      </AuthProvider>
    </BrowserRouter>
  )
}
