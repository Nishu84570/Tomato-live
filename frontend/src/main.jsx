import { StrictMode } from "react";

import { createRoot } from "react-dom/client";

import "./styles/index.css";

import App from "./App.jsx";

import { ThemeProvider } from "./context/ThemeContext";

import ThemeToggle from "./components/ThemeToggle";

import "./styles/premium.css";

import "./styles/theme.css";

createRoot(
    document.getElementById("root")
).render(
    <StrictMode>
        <ThemeProvider>
            <App />

            <div className="tomato-auth-theme">
                <ThemeToggle />
            </div>
        </ThemeProvider>
    </StrictMode>
);