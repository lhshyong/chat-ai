import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// Script-tag bundle with React included, served by the Spring Boot starter under /assistant-ui/.
export default defineConfig({
  plugins: [react()],
  define: { 'process.env.NODE_ENV': JSON.stringify('production') },
  build: {
    outDir: '../assistant-spring-boot-starter/src/main/resources/META-INF/resources/assistant-ui',
    emptyOutDir: true,
    lib: {
      entry: 'src/embed.tsx',
      formats: ['iife'],
      name: 'PicosoftAssistant',
      fileName: () => 'assistant-widget.js',
      cssFileName: 'assistant-widget',
    },
  },
});
