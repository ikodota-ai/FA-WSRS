import { defineConfig } from "vite";
import uni from "@dcloudio/vite-plugin-uni";

// https://vitejs.dev/config/
export default defineConfig({
  base: process.env.UNI_PLATFORM === "h5" ? "/h5/" : "/",
  plugins: [uni()],
  server: {
    port: 8082,
    proxy: {
      "/store-api": {
        target: "http://127.0.0.1:8081",
        changeOrigin: true,
      },
      "/fawrs": {
        target: "http://127.0.0.1:8081",
        changeOrigin: true,
      },
    },
  },
});
