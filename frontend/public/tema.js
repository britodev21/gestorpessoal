// Aplica o tema antes da primeira pintura, para a tela não piscar (§10.8). O app assume depois (services/theme.ts).
(function () {
  var preference = null
  try {
    preference = localStorage.getItem('gestor.tema')
  } catch (error) {
    preference = null
  }
  var dark = preference === 'dark'
    || (preference !== 'light' && window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches)
  document.documentElement.dataset.theme = dark ? 'dark' : 'light'
})()
