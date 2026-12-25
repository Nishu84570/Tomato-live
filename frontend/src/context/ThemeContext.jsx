import {
    createContext,
    useContext,
    useLayoutEffect,
    useMemo,
    useState,
    useCallback,
} from "react";

const STORAGE_KEY = "tomato-ai-theme";

const ThemeContext = createContext(null);

function getInitialTheme() {
    try {
        const savedTheme =
            localStorage.getItem(STORAGE_KEY);

        if (
            savedTheme === "light" ||
            savedTheme === "dark"
        ) {
            return savedTheme;
        }
    } catch {
        // Storage may be unavailable.
    }

    return "light";
}

export function ThemeProvider({ children }) {
    const [theme, setTheme] = useState(
        getInitialTheme
    );

    useLayoutEffect(() => {
        const root = document.documentElement;

        root.dataset.theme = theme;

        root.style.colorScheme = theme;

        try {
            localStorage.setItem(
                STORAGE_KEY,
                theme
            );
        } catch {
            // Theme continues working without storage.
        }
    }, [theme]);

    const toggleTheme = useCallback(() => {
        setTheme((previousTheme) =>
            previousTheme === "dark"
                ? "light"
                : "dark"
        );
    }, []);

    const changeTheme = useCallback((nextTheme) => {
        if (
            nextTheme === "dark" ||
            nextTheme === "light"
        ) {
            setTheme(nextTheme);
        }
    }, []);

    const value = useMemo(
        () => ({
            theme,
            isDark: theme === "dark",
            toggleTheme,
            setTheme: changeTheme,
        }),
        [theme, toggleTheme, changeTheme]
    );

    return (
        <ThemeContext.Provider value={value}>
            {children}
        </ThemeContext.Provider>
    );
}

export function useTheme() {
    const context = useContext(ThemeContext);

    if (!context) {
        throw new Error(
            "useTheme must be used inside ThemeProvider."
        );
    }

    return context;
}