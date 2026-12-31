import {
    createContext,
    useContext,
    useEffect,
    useState,
    useCallback,
} from "react";

import api, {

    readSession,

    saveSession,

    clearSession,

    refreshSession,

    authenticate,

    logoutSession,

    tokenNeedsRefresh,

    wasManuallyLoggedOut,

    SESSION_EXPIRED_EVENT,

    SESSION_REFRESHED_EVENT,

    LOGOUT_KEY,

} from "../api/client";


const AuthContext =
    createContext(null);


const WELCOME_KEY =
    "tomato_new_account_welcome";


function publicUser(session) {

    return {

        id: session.id,

        name: session.name || "",

        email: session.email || "",

        role: session.role,

        world: session.world ?? "VIRTUAL",

    };
}


function clearWelcomeFlag() {

    try {

        sessionStorage.removeItem(WELCOME_KEY);

    } catch {

        // Browser storage unavailable.
    }
}


function setWelcomeFlag(userId) {

    try {

        sessionStorage.setItem(

            WELCOME_KEY,

            String(userId)
        );

    } catch {

        // Browser storage unavailable.
    }
}


export function AuthProvider({ children }) {

    const [user, setUser] =
        useState(null);


    const [loading, setLoading] =
        useState(true);


    const [sessionMessage, setSessionMessage] =
        useState("");


    // ==========================================
    // SESSION EVENTS
    // ==========================================

    useEffect(() => {

        function handleExpiration() {

            setUser(null);

            setSessionMessage(

                "Your saved session is no longer valid. Please sign in again."
            );
        }


        function handleRefresh() {

            if (wasManuallyLoggedOut()) {

                return;
            }


            const session = readSession();


            if (session) {

                setUser(
                    publicUser(session)
                );

                setSessionMessage("");
            }
        }


        function handleStorage(event) {

            if (

                event.key === LOGOUT_KEY

                &&

                event.newValue === "true"

            ) {

                clearSession();

                clearWelcomeFlag();

                setUser(null);

                setSessionMessage("");
            }
        }


        window.addEventListener(

            SESSION_EXPIRED_EVENT,

            handleExpiration
        );


        window.addEventListener(

            SESSION_REFRESHED_EVENT,

            handleRefresh
        );


        window.addEventListener(

            "storage",

            handleStorage
        );


        return () => {

            window.removeEventListener(

                SESSION_EXPIRED_EVENT,

                handleExpiration
            );


            window.removeEventListener(

                SESSION_REFRESHED_EVENT,

                handleRefresh
            );


            window.removeEventListener(

                "storage",

                handleStorage
            );
        };

    }, []);


    // ==========================================
    // RESTORE SESSION
    // ==========================================

    useEffect(() => {

        let active = true;


        const controller =
            new AbortController();


        async function restoreSession() {

            if (wasManuallyLoggedOut()) {

                clearSession();

                clearWelcomeFlag();


                if (active) {

                    setUser(null);

                    setLoading(false);
                }


                return;
            }


            try {

                let session = readSession();


                if (

                    !session

                    ||

                    tokenNeedsRefresh(

                        session.token,

                        300
                    )

                ) {

                    session =
                        await refreshSession();
                }


                const response = await api.get(

                    "/auth/me",

                    {

                        signal: controller.signal,

                    }
                );


                if (

                    !active

                    ||

                    controller.signal.aborted

                    ||

                    wasManuallyLoggedOut()

                ) {

                    return;
                }


                const latest =
                    readSession() || session;


                if (response.data.id !== latest.id) {

                    throw new Error(

                        "Invalid session identity."
                    );
                }


                const updatedSession = {

                    ...latest,

                    id: response.data.id,

                    role: response.data.role,

                    world: response.data.world
                        ?? latest.world
                        ?? "VIRTUAL",

                };


                saveSession(updatedSession);


                setUser(
                    publicUser(updatedSession)
                );


                setSessionMessage("");

            } catch (error) {

                if (

                    !active

                    ||

                    controller.signal.aborted

                    ||

                    wasManuallyLoggedOut()

                ) {

                    return;
                }


                const existing =
                    readSession();


                const status =
                    error.response?.status;


                if (status === 401 || status === 403) {

                    clearSession();

                    setUser(null);


                    if (existing) {

                        setSessionMessage(

                            "Your saved session has expired. Please sign in again."
                        );
                    }

                } else {

                    if (

                        existing

                        &&

                        !tokenNeedsRefresh(

                            existing.token,

                            0
                        )

                    ) {

                        setUser(

                            publicUser(existing)
                        );

                    } else {

                        setUser(null);

                        setSessionMessage(

                            "Unable to restore your session. Please try again."
                        );
                    }
                }

            } finally {

                if (active) {

                    setLoading(false);
                }
            }
        }


        restoreSession();


        return () => {

            active = false;

            controller.abort();
        };

    }, []);


    // ==========================================
    // AUTOMATIC JWT REFRESH
    // ==========================================

    useEffect(() => {

        if (!user) {

            return;
        }


        async function renewIfRequired() {

            if (

                document.hidden

                ||

                wasManuallyLoggedOut()

            ) {

                return;
            }


            const session =
                readSession();


            if (

                !session

                ||

                !tokenNeedsRefresh(

                    session.token,

                    300
                )

            ) {

                return;
            }


            try {

                await refreshSession();

            } catch (error) {

                if (

                    error.response?.status === 401

                    ||

                    error.response?.status === 403

                ) {

                    clearSession();


                    window.dispatchEvent(

                        new Event(

                            SESSION_EXPIRED_EVENT
                        )
                    );
                }
            }
        }


        const interval = window.setInterval(

            renewIfRequired,

            60000
        );


        document.addEventListener(

            "visibilitychange",

            renewIfRequired
        );


        window.addEventListener(

            "focus",

            renewIfRequired
        );


        window.addEventListener(

            "online",

            renewIfRequired
        );


        return () => {

            window.clearInterval(interval);


            document.removeEventListener(

                "visibilitychange",

                renewIfRequired
            );


            window.removeEventListener(

                "focus",

                renewIfRequired
            );


            window.removeEventListener(

                "online",

                renewIfRequired
            );
        };

    }, [user?.id]);


    // ==========================================
    // ACCEPT AUTHENTICATION
    // ==========================================

    function acceptAuthentication(data) {

        const allowedRoles = [

            "CUSTOMER",

            "RESTAURANT",

            "RIDER",

            "ADMIN",

        ];


        if (

            !data?.id

            ||

            typeof data.token !== "string"

            ||

            !data.token

            ||

            !allowedRoles.includes(data.role)

        ) {

            throw new Error(

                "Invalid authentication response"
            );
        }


        saveSession(data);


        const authenticatedUser =
            publicUser(data);


        setUser(authenticatedUser);

        setSessionMessage("");


        return authenticatedUser;
    }


    // ==========================================
    // LOGIN
    // ==========================================

    async function login(email, password) {

        clearWelcomeFlag();


        const data = await authenticate(

            "/auth/login",

            {

                email: email.trim(),

                password,

            }
        );


        return acceptAuthentication(data);
    }


    // ==========================================
    // REGISTER
    // ==========================================

    async function register(
        name,
        email,
        password,
        world = "VIRTUAL"
    ) {

        const data = await authenticate(

            "/auth/register",

            {

                name: name.trim(),

                email: email.trim(),

                password,

                world,

            }
        );


        // Welcome announcement is allowed only
        // after creating a new customer account.

        if (data?.id && data.role === "CUSTOMER") {

            setWelcomeFlag(data.id);
        }


        return acceptAuthentication(data);
    }


    // ==========================================
    // UPDATE PROFILE NAME
    // ==========================================

    const updateProfileName = useCallback(

        (customerId, name) => {

            const session =
                readSession();


            if (

                !session

                ||

                session.id !== customerId

            ) {

                return;
            }


            saveSession({

                ...session,

                name,

            });


            setUser(previous => {

                if (

                    !previous

                    ||

                    previous.id !== customerId

                ) {

                    return previous;
                }


                if (previous.name === name) {

                    return previous;
                }


                return {

                    ...previous,

                    name,

                };
            });
        },

        []
    );


    // ==========================================
    // LOGOUT
    // ==========================================


    async function logout() {

        clearWelcomeFlag();

        setUser(null);

        setSessionMessage("");


        const revoked =
            await logoutSession();


        if (!revoked) {

            setSessionMessage(

                "Logged out locally. Server logout could not be confirmed because of a connection problem."
            );
        }
    }


    return (

        <AuthContext.Provider

            value={{

                user,

                loading,

                sessionMessage,

                isAuthenticated: Boolean(user),

                login,

                register,

                logout,

                updateProfileName,

            }}

        >

            {children}

        </AuthContext.Provider>

    );
}


export function useAuth() {

    const context =
        useContext(AuthContext);


    if (!context) {

        throw new Error(

            "useAuth must be used inside AuthProvider"
        );
    }


    return context;
}


export default AuthContext;
