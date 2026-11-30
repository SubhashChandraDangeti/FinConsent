import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

const backend = process.env.FINCONSENT_API_TARGET || "http://localhost:8080";

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      "/api": backend,
      "/actuator": backend,
    },
  },
});
