import { defineConfig } from "vitest/config";

import react from "@vitejs/plugin-react";

export default defineConfig({
    plugins: [react()],

    test: {
        environment: "jsdom",

        globals: false,

        setupFiles: [
            "./src/test/setup.js",
        ],

        include: [
            "src/**/*.test.js",
            "src/**/*.test.jsx",
        ],

        clearMocks: true,

        restoreMocks: true,

        testTimeout: 10000,

        hookTimeout: 10000,

        coverage: {
            provider: "v8",

            reporter: [
                "text",
                "html",
                "json-summary",
            ],

            reportsDirectory: "./coverage",

            include: [
                "src/**/*.{js,jsx}",
            ],

            exclude: [
                "src/test/**",

                "src/**/*.test.js",

                "src/**/*.test.jsx",

                "src/main.jsx",
            ],
        },
    },
});