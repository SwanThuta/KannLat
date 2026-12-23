import { defineConfig, loadEnv } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig(({ mode }) => {
  if (mode === "release") {
    const config = loadEnv(mode, process.cwd(), "VITE_FIREBASE_");
    const required = ["API_KEY", "AUTH_DOMAIN", "PROJECT_ID", "APP_ID"];
    if (required.some((key) => !config[`VITE_FIREBASE_${key}`])) {
      throw new Error("Missing Firebase release configuration. See web/README.md.");
    }
    if (config.VITE_FIREBASE_PROJECT_ID !== "kannlat-dev") {
      throw new Error("The release Firebase project must match the configured kannlat-dev deployment target.");
    }
  }
  return { plugins: [react()] };
});
