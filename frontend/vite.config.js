import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig({

  plugins: [react()],

  server: {

    host: "localhost",

    port: 5173,

    strictPort: true,

    proxy: {

      "/api": {

        target:
          process.env.TOMATO_BACKEND_URL ||
          "http://localhost:8080",

        changeOrigin: true,

      },

    },

  },

  preview: {

    port: 4173,

  },

});