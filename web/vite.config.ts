/// <reference types="vitest/config" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

export default defineConfig({
  base: '/Komnibus/',
  plugins: [
    react(),
    VitePWA({
      registerType: 'autoUpdate',
      includeAssets: ['icon.svg', 'icon-192.png', 'icon-512.png', 'pulllist.json'],
      manifest: {
        name: 'Komnibus',
        short_name: 'Komnibus',
        description: 'Open-source comic, manga, and webtoon reader for iPadOS, iOS, and desktop.',
        theme_color: '#05070C',
        background_color: '#05070C',
        display: 'standalone',
        orientation: 'any',
        scope: '/Komnibus/',
        start_url: '/Komnibus/',
        icons: [
          {
            src: 'icon-192.png',
            sizes: '192x192',
            type: 'image/png',
            purpose: 'any maskable',
          },
          {
            src: 'icon-512.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'any maskable',
          },
          {
            src: 'icon.svg',
            sizes: 'any',
            type: 'image/svg+xml',
          },
        ],
      },
      workbox: {
        globPatterns: ['**/*.{js,css,html,svg,png,json,woff2}'],
        runtimeCaching: [
          {
            urlPattern: /\/pulllist\.json$/,
            handler: 'StaleWhileRevalidate',
            options: {
              cacheName: 'komnibus-pulllist',
              expiration: { maxEntries: 4, maxAgeSeconds: 86400 },
            },
          },
          {
            urlPattern: /^https:\/\/freshcomics\.s3\.amazonaws\.com\/.*/i,
            handler: 'CacheFirst',
            options: {
              cacheName: 'komnibus-covers',
              expiration: { maxEntries: 200, maxAgeSeconds: 60 * 60 * 24 * 14 },
            },
          },
        ],
      },
    }),
  ],
  test: {
    environment: 'jsdom',
    globals: true,
    include: ['src/__tests__/**/*.test.ts'],
  },
});
