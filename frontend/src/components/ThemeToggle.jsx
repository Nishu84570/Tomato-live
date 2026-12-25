import {
    Moon,
    Sun,
} from "lucide-react";

import {
    useTheme,
} from "../context/ThemeContext";

export default function ThemeToggle() {
    const {
        isDark,
        toggleTheme,
    } = useTheme();

    const label = isDark
        ? "Switch to light mode"
        : "Switch to dark mode";

    return (
        <button
            type="button"
            className={`tomato-theme-toggle ${
                isDark ? "theme-dark" : "theme-light"
            }`}
            onClick={toggleTheme}
            title={label}
            aria-label="Dark mode"
            aria-pressed={isDark}
        >
            <span
                className="tomato-theme-toggle-icon"
                key={isDark ? "sun" : "moon"}
                aria-hidden="true"
            >
                {isDark ? (
                    <Sun
                        size={20}
                        strokeWidth={1.9}
                    />
                ) : (
                    <Moon
                        size={20}
                        strokeWidth={1.9}
                    />
                )}
            </span>
        </button>
    );
}