import react from '@vitejs/plugin-react'
import { VitePWA } from 'vite-plugin-pwa'
import { defineConfig } from 'vitest/config'

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    react(),
    // PWA somente online: o service worker cacheia só o app shell. Respostas de /api nunca são
    // cacheadas (docs/architecture.md §8).
    VitePWA({
      // Versão nova espera o "Atualizar" (decisão 111): um formulário pela metade não se perde.
      registerType: 'prompt',
      injectRegister: false,
      includeAssets: ['favicon.ico', 'apple-touch-icon-180x180.png', 'logo.svg', 'tema.js'],
      manifest: {
        id: '/',
        scope: '/',
        name: 'Gestor Pessoal',
        short_name: 'Gestor',
        description: 'Organização e controle financeiro pessoal',
        lang: 'pt-BR',
        categories: ['finance'],
        // O fundo da tela clara (decisão 112); com o app aberto, o tema-color acompanha o tema escolhido.
        theme_color: '#f4f6f3',
        background_color: '#f4f6f3',
        display: 'standalone',
        start_url: '/',
        icons: [
          { src: 'pwa-64x64.png', sizes: '64x64', type: 'image/png' },
          { src: 'pwa-192x192.png', sizes: '192x192', type: 'image/png' },
          { src: 'pwa-512x512.png', sizes: '512x512', type: 'image/png' },
          { src: 'maskable-icon-512x512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
        ],
        // Tocar e segurar o ícone do app (§10.10).
        shortcuts: [
          { name: 'Lançar despesa', url: '/movimentacoes/nova?tipo=EXPENSE', icons: [{ src: 'pwa-192x192.png', sizes: '192x192' }] },
          { name: 'Lançar receita', url: '/movimentacoes/nova?tipo=INCOME', icons: [{ src: 'pwa-192x192.png', sizes: '192x192' }] },
          { name: 'Importar extrato', url: '/movimentacoes/importar', icons: [{ src: 'pwa-192x192.png', sizes: '192x192' }] },
        ],
      },
      workbox: {
        // A versão nova, depois do "Atualizar", assume também a página da primeira visita (main.tsx recarrega).
        clientsClaim: true,
        navigateFallback: '/index.html',
        navigateFallbackDenylist: [/^\/api\//],
        runtimeCaching: [],
      },
    }),
  ],
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: './src/test/setup.ts',
  },
})
