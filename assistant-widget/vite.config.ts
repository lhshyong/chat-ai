import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// npm package: ES module, React as a peer dependency.
export default defineConfig({
  plugins: [react()],
  build: {
    outDir: 'dist',
    lib: {
      entry: 'src/index.ts',
      formats: ['es'],
      fileName: () => 'assistant-widget.js',
      cssFileName: 'assistant-widget',
    },
    rollupOptions: {
      external: ['react', 'react-dom', 'react-dom/client', 'react/jsx-runtime'],
    },
  },
  server: {
    proxy: { '/assistant': 'http://localhost:8080' },
  },
  test: {
    environment: 'jsdom',
  },
});
