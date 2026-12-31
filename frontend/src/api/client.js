import axios from "axios";


export const SESSION_KEY =
    "tomato_ai_session";


export const SESSION_EXPIRED_EVENT =
    "tomato:session-expired";


export const SESSION_REFRESHED_EVENT =
    "tomato:session-refreshed";


export const LOGOUT_KEY =
    "tomato_manual_logout";


const BASE_URL =

    import.meta.env.VITE_API_BASE_URL

    || "/api";


let refreshPromise = null;

let logoutPromise = null;


// ==========================================
// SESSION STORAGE
// ==========================================

export function readSession() {

    try {

        const raw =

            sessionStorage.getItem(
                SESSION_KEY
            );


        if (!raw) {

            return null;
        }


        const session =
            JSON.parse(raw);


        if (

            !session

            ||

            typeof session.token !== "string"

            ||

            !session.token

            ||

            !session.id

        ) {

            clearSession();

            return null;
        }


        return session;

    } catch {

        clearSession();

        return null;
    }
}


export function saveSession(session) {

    sessionStorage.setItem(

        SESSION_KEY,

        JSON.stringify(session)
    );
}


export function clearSession() {

    sessionStorage.removeItem(
        SESSION_KEY
    );
}


// ==========================================
// MANUAL LOGOUT STATE
// ==========================================

export function wasManuallyLoggedOut() {

    try {

        return localStorage.getItem(
            LOGOUT_KEY
        ) === "true";

    } catch {

        return false;
    }
}


export function clearLogoutMarker() {

    try {

        localStorage.removeItem(
            LOGOUT_KEY
        );

    } catch {

        // Browser storage unavailable.
    }
}


function markManualLogout() {

    try {

        localStorage.setItem(

            LOGOUT_KEY,

            "true"
        );

    } catch {

        // Browser storage unavailable.
    }
}


// ==========================================
// JWT EXPIRY
// ==========================================

export function tokenNeedsRefresh(

    token,

    bufferSeconds = 300

) {

    if (!token) {

        return true;
    }


    try {

        const encoded = token

            .split(".")[1]

            .replace(/-/g, "+")

            .replace(/_/g, "/");


        const padded =

            encoded.padEnd(

                Math.ceil(encoded.length / 4) * 4,

                "="
            );


        const payload =

            JSON.parse(atob(padded));


        if (!Number.isFinite(payload.exp)) {

            return true;
        }


        const now =
            Date.now() / 1000;


        return payload.exp <=

            now + bufferSeconds;

    } catch {

        return true;
    }
}


// ==========================================
// AUTH CLIENT WITHOUT INTERCEPTORS
// ==========================================

const authApi = axios.create({

    baseURL: BASE_URL,

    timeout: 15000,

    withCredentials: true,

    headers: {

        Accept: "application/json",

        "Content-Type": "application/json",

    },

});


// ==========================================
// MAIN API CLIENT
// ==========================================

const api = axios.create({

    baseURL: BASE_URL,

    timeout: 15000,

    headers: {

        Accept: "application/json",

        "Content-Type": "application/json",

    },

});


// ==========================================
// NOTIFY SESSION EXPIRATION
// ==========================================

function expireSession() {

    clearSession();


    window.dispatchEvent(

        new Event(
            SESSION_EXPIRED_EVENT
        )
    );
}


// ==========================================
// AUTOMATIC SESSION RENEWAL
// ==========================================

export function refreshSession(targetWorld = null) {

    if (wasManuallyLoggedOut()) {

        return Promise.reject(

            new Error("Session was logged out.")
        );
    }


    // Only one refresh request per browser tab.

    if (refreshPromise) {

        return targetWorld === null
            ? refreshPromise
            : refreshPromise.then(
                () => refreshSession(targetWorld)
            );
    }


    const previous = readSession();

    if (targetWorld !== null &&
            (!previous?.id ||
                !["REAL", "VIRTUAL"].includes(targetWorld))) {

        return Promise.reject(
            new Error("Invalid world switch request")
        );
    }


    refreshPromise = (

        async () => {

            const response = await authApi.post(

                "/auth/login",

                targetWorld === null
                    ? {}
                    : {
                        world: targetWorld,
                        accountId: previous.id,
                    },

                {

                    params: {

                        mode: "refresh",

                    },

                }
            );


            const session =
                response.data;


            if (

                !session?.id

                ||

                typeof session.token !== "string"

                ||

                !session.token

            ) {

                throw new Error(

                    "Invalid refresh response."
                );
            }


            if (wasManuallyLoggedOut()) {

                throw new Error(

                    "Session was logged out."
                );
            }


            // Prevent one account's cookie from
            // silently replacing another account.

            if (

                previous?.id

                && previous.id !== session.id

            ) {

                expireSession();


                throw new Error(

                    "Session account has changed."
                );
            }


            if (targetWorld !== null && session.world !== targetWorld) {
                throw new Error("World switch was not confirmed");
            }

            saveSession(session);


            window.dispatchEvent(

                new Event(
                    SESSION_REFRESHED_EVENT
                )
            );


            return session;

        }

    )().finally(() => {

        refreshPromise = null;
    });


    return refreshPromise;
}


// ==========================================
// LOGIN / REGISTER REQUEST
// ==========================================

export async function authenticate(

    endpoint,

    payload

) {

    if (logoutPromise) {

        await logoutPromise;
    }


    if (refreshPromise) {

        try {

            await refreshPromise;

        } catch {

            // A new explicit login is allowed.
        }
    }


    const response = await authApi.post(

        endpoint,

        payload
    );


    clearLogoutMarker();


    return response.data;
}


// ==========================================
// SERVER LOGOUT
// ==========================================

export function logoutSession() {

    markManualLogout();

    clearSession();


    if (logoutPromise) {

        return logoutPromise;
    }


    logoutPromise = (

        async () => {

            if (refreshPromise) {

                try {

                    await refreshPromise;

                } catch {

                    // Continue with revocation.
                }
            }


            try {

                await authApi.post(

                    "/auth/login",

                    {},

                    {

                        params: {

                            mode: "logout",

                        },

                    }
                );


                return true;

            } catch {

                // Local logout remains effective.
                // Server revocation requires connectivity.

                return false;
            }

        }

    )().finally(() => {

        logoutPromise = null;
    });


    return logoutPromise;
}


// ==========================================
// REQUEST INTERCEPTOR
// ==========================================

api.interceptors.request.use(

    async (config) => {

        if (config.skipAuth) {

            return config;
        }


        let session = readSession();


        if (

            session?.token

            &&

            tokenNeedsRefresh(

                session.token,

                300
            )

            &&

            !wasManuallyLoggedOut()

        ) {

            try {

                session =
                    await refreshSession();

            } catch (error) {

                if (error.response?.status === 401) {

                    expireSession();

                    throw error;
                }


                // Temporary connection failures do not
                // immediately destroy the saved session.

                session = readSession();
            }
        }


        if (

            session?.token

            &&

            !wasManuallyLoggedOut()

        ) {

            config.headers.Authorization =

                `Bearer ${session.token}`;
        }


        return config;
    },


    error => Promise.reject(error)

);


// ==========================================
// RESPONSE INTERCEPTOR
// ==========================================

api.interceptors.response.use(

    response => response,


    async error => {

        const config =
            error.config;


        if (

            !config

            ||

            config.skipAuth

            ||

            config._sessionRetried

            ||

            error.response?.status !== 401

            ||

            wasManuallyLoggedOut()

        ) {

            return Promise.reject(error);
        }


        const current =
            readSession();


        if (!current?.token) {

            return Promise.reject(error);
        }


        config._sessionRetried = true;


        try {

            const originalToken =

                config.headers?.Authorization;


            let session =
                readSession();


            if (

                !originalToken

                ||

                originalToken === `Bearer ${session?.token}`

            ) {

                session =

                    await refreshSession();
            }


            config.headers.Authorization =

                `Bearer ${session.token}`;


            return api(config);

        } catch (refreshError) {

            if (

                refreshError.response?.status === 401

                ||

                refreshError.response?.status === 403

            ) {

                expireSession();
            }


            return Promise.reject(refreshError);
        }
    }

);


// ==========================================
// CONSISTENT ERROR HANDLING
// ==========================================

export function getApiError(error) {

    if (axios.isCancel(error)) {

        return "Request cancelled.";
    }


    if (error.code === "ECONNABORTED") {

        return "The server took too long to respond. Please try again.";
    }


    if (!error.response) {

        return "Unable to connect to Tomato server. Please check your connection.";
    }


    const data =
        error.response.data;


    const status =
        error.response.status;


    if (typeof data?.error?.message === "string") {

        return data.error.message;
    }


    if (typeof data?.message === "string") {

        return data.message;
    }


    switch (status) {

        case 400:

            return "Invalid request. Please check your details.";


        case 401:

            return "Invalid credentials or expired session.";


        case 403:

            return "You do not have permission to perform this action.";


        case 404:

            return "The requested resource was not found.";


        case 409:

            return "The request conflicts with existing data.";


        case 429:

            return "Too many requests. Please try again later.";


        default:

            return "Something went wrong. Please try again.";
    }
}


export default api;
