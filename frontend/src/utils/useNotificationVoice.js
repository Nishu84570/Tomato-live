import {
    useCallback,
    useEffect,
    useRef,
    useState,
} from "react";

// ==========================================
// VOICE CONFIGURATION
// ==========================================

const WELCOME_KEY =
    "tomato_new_account_welcome";

const MAX_HISTORY_SIZE = 2000;

export const VOICE_PROFILES = [
    {
        id: "natural",
        name: "Natural",
        description: "Balanced and natural",
        rate: 1.0,
        pitch: 1.0,
        voiceIndex: 0,
        preview:
            "Hello! I am your Tomato voice assistant.",
    },
    {
        id: "nova",
        name: "Nova",
        description: "Bright and energetic",
        rate: 1.06,
        pitch: 1.12,
        voiceIndex: 1,
        preview:
            "Hello! Your Tomato updates are ready.",
    },
    {
        id: "deep",
        name: "Deep",
        description: "Deep and confident",
        rate: 0.95,
        pitch: 0.82,
        voiceIndex: 2,
        preview:
            "Welcome. I will keep you updated.",
    },
    {
        id: "calm",
        name: "Calm",
        description: "Soft and relaxing",
        rate: 0.88,
        pitch: 1.0,
        voiceIndex: 3,
        preview:
            "Hello. Your Tomato assistant is here.",
    },
    {
        id: "clear",
        name: "Clear",
        description: "Clear and slightly faster",
        rate: 1.12,
        pitch: 1.02,
        voiceIndex: 4,
        preview:
            "Hello! Stay updated with Tomato.",
    },
];

// ==========================================
// VOICE MESSAGES
// ==========================================

const VOICE_MESSAGES = {

    ACCOUNT_SIGNED_IN:
        "Welcome to Tomato app.",

    PAYMENT_SUCCEEDED:
        "Your order has been placed successfully.",

    ORDER_ARRIVED:
        "Your order has arrived. Please receive it.",

    ORDER_DELIVERED:
        "Your order has been received successfully. Enjoy your meal.",

    ORDER_CANCELLED:
        "Your order has been successfully cancelled.",

    DAILY_CHECK_IN_REWARD:
        "You successfully claimed your daily coins.",

    WEEKLY_REWARD_CREDITED:
        "You successfully claimed your weekly coins.",
};

// ==========================================
// SUPPORTED NOTIFICATION TYPES
// ==========================================

const SUPPORTED_TYPES = new Set([
    "ACCOUNT_SIGNED_IN",
    "PAYMENT_SUCCEEDED",
    "ORDER_ARRIVED",
    "ORDER_DELIVERED",
    "ORDER_CANCELLED",
    "DAILY_CHECK_IN_REWARD",
    "WEEKLY_REWARD_CREDITED",
    "QUIZ_REWARD",
]);

function getNotificationType(notification) {

    if (typeof notification === "string") {
        return notification;
    }

    return (
        notification?.type ||
        notification?.notificationType ||
        notification?.notification_type ||
        ""
    );
}

export function isSupportedNotification(notification) {

    return SUPPORTED_TYPES.has(
        getNotificationType(notification)
    );
}

// ==========================================
// STORAGE KEYS
// ==========================================

function enabledKey(userId) {

    return `tomato_voice_enabled:${userId}`;
}

function profileKey(userId) {

    return `tomato_voice_profile:${userId}`;
}

function historyKey(userId) {

    return `tomato_voice_history:${userId}`;
}

function welcomeAnnouncedKey(userId) {

    return `tomato_welcome_announced:${userId}`;
}

// ==========================================
// STORAGE UTILITIES
// ==========================================

function readStorage(key) {

    try {
        return localStorage.getItem(key);
    } catch {
        return null;
    }
}

function writeStorage(key, value) {

    try {
        localStorage.setItem(key, value);
    } catch {
        // Allow notifications without local storage.
    }
}

function readEnabled(userId) {

    const value = readStorage(
        enabledKey(userId)
    );

    return !["off", "false", "0"].includes(value);
}

function readProfile(userId) {

    const saved = readStorage(
        profileKey(userId)
    );

    return VOICE_PROFILES.some(
        profile => profile.id === saved
    )
        ? saved
        : "natural";
}

function readHistory(userId) {

    try {
        const parsed = JSON.parse(
            readStorage(historyKey(userId)) ||
            "[]"
        );

        return new Set(
            Array.isArray(parsed)
                ? parsed.map(String)
                : []
        );

    } catch {

        return new Set();
    }
}

function saveHistory(userId, history) {

    const items = Array.from(history)
        .slice(-MAX_HISTORY_SIZE);

    writeStorage(
        historyKey(userId),
        JSON.stringify(items)
    );
}

// ==========================================
// SPEECH ENGINE
// ==========================================

function speechSupported() {

    return (
        typeof window !== "undefined" &&
        "speechSynthesis" in window &&
        "SpeechSynthesisUtterance" in window
    );
}

function getBrowserVoices() {

    if (!speechSupported()) {
        return [];
    }

    const voices =
        window.speechSynthesis.getVoices();

    const englishVoices = voices.filter(
        voice => voice.lang
            ?.toLowerCase()
            .startsWith("en")
    );

    return (
        englishVoices.length
            ? englishVoices
            : voices
    ).slice().sort((first, second) => {

        if (first.default && !second.default) {
            return -1;
        }

        if (!first.default && second.default) {
            return 1;
        }

        return first.name.localeCompare(
            second.name
        );
    });
}

// ==========================================
// NOTIFICATION MESSAGE
// ==========================================

function getMessage(notification) {

    const type =
        getNotificationType(notification);

    if (type === "QUIZ_REWARD") {

        /*
         * Use actual earned coins returned
         * by the backend.
         *
         * Never invent a reward amount.
         */

        return notification?.message || "";
    }

    return VOICE_MESSAGES[type] || "";
}

function getCreatedTime(notification) {

    const value =
        notification?.createdAt ||
        notification?.created_at;

    if (!value) {
        return null;
    }

    const timestamp = new Date(value).getTime();

    return Number.isFinite(timestamp)
        ? timestamp
        : null;
}

// ==========================================
// VOICE NOTIFICATION HOOK
// ==========================================

export default function useNotificationVoice(userId) {

    const accountId =
        userId == null
            ? ""
            : String(userId);

    const supported = speechSupported();

    const [enabled, setEnabled] =
        useState(() => readEnabled(accountId));

    const [selectedVoice, setSelectedVoice] =
        useState(() => readProfile(accountId));

    const [availableVoices, setAvailableVoices] =
        useState(getBrowserVoices);

    const accountRef = useRef(accountId);

    const enabledRef = useRef(enabled);

    const selectedRef = useRef(selectedVoice);

    const voicesRef = useRef(availableVoices);

    const historyRef = useRef(
        readHistory(accountId)
    );

    const queueRef = useRef([]);

    const currentSpeechRef = useRef(null);

    const firstObservationRef = useRef(true);

    const sessionStartRef = useRef(Date.now());

    const unlockedRef = useRef(
        typeof navigator !== "undefined" &&
        Boolean(
            navigator.userActivation?.hasBeenActive
        )
    );

    // ======================================
    // STOP VOICE PLAYBACK
    // ======================================

    const stopPlayback = useCallback(() => {

        queueRef.current = [];

        currentSpeechRef.current = null;

        if (speechSupported()) {

            window.speechSynthesis.cancel();
        }

    }, []);

    // ======================================
    // PLAY QUEUED NOTIFICATIONS
    // ======================================

    const playNext = useCallback(
        function playQueuedVoice() {

            if (
                !speechSupported() ||
                !enabledRef.current ||
                !unlockedRef.current ||
                currentSpeechRef.current ||
                queueRef.current.length === 0
            ) {
                return;
            }

            const message =
                queueRef.current.shift();

            if (!message) {
                return;
            }

            const profile =
                VOICE_PROFILES.find(
                    value =>
                        value.id === selectedRef.current
                ) ||
                VOICE_PROFILES[0];

            const utterance =
                new SpeechSynthesisUtterance(message);

            utterance.lang = "en-US";

            utterance.rate = profile.rate;

            utterance.pitch = profile.pitch;

            utterance.volume = 1;

            const voices = voicesRef.current;

            const selectedEngine =
                voices[profile.voiceIndex] ||
                voices[0];

            if (selectedEngine) {

                utterance.voice = selectedEngine;

                utterance.lang =
                    selectedEngine.lang ||
                    "en-US";
            }

            currentSpeechRef.current = utterance;

            const finish = () => {

                if (
                    currentSpeechRef.current !== utterance
                ) {
                    return;
                }

                currentSpeechRef.current = null;

                playQueuedVoice();
            };

            utterance.onend = finish;

            utterance.onerror = finish;

            try {

                window.speechSynthesis.speak(
                    utterance
                );

            } catch {

                finish();
            }
        },
        []
    );

    // ======================================
    // ADD VOICE TO QUEUE
    // ======================================

    const enqueueVoice = useCallback(
        message => {

            if (
                !enabledRef.current ||
                typeof message !== "string" ||
                !message.trim()
            ) {
                return;
            }

            queueRef.current.push(
                message.trim()
            );

            playNext();
        },
        [playNext]
    );

    // ======================================
    // ONE-TIME NEW ACCOUNT WELCOME
    // ======================================

    const announceWelcome = useCallback(() => {

        if (!accountId) {
            return;
        }

        try {

            const pendingWelcome =
                sessionStorage.getItem(
                    WELCOME_KEY
                );

            if (
                pendingWelcome !== accountId
            ) {
                return;
            }

            const announced =
                readStorage(
                    welcomeAnnouncedKey(accountId)
                );

            if (
                announced &&
                !["false", "off", "0"].includes(
                    announced
                )
            ) {

                sessionStorage.removeItem(
                    WELCOME_KEY
                );

                return;
            }

            if (!enabledRef.current) {
                return;
            }

            writeStorage(
                welcomeAnnouncedKey(accountId),
                "true"
            );

            sessionStorage.removeItem(
                WELCOME_KEY
            );

            enqueueVoice(
                VOICE_MESSAGES.ACCOUNT_SIGNED_IN
            );

        } catch {

            // Ignore unavailable session storage.
        }

    }, [
        accountId,
        enqueueVoice,
    ]);

    // ======================================
    // UNLOCK BROWSER SPEECH
    // ======================================

    const unlockVoice = useCallback(() => {

        if (!speechSupported()) {
            return;
        }

        unlockedRef.current = true;

        try {

            window.speechSynthesis.resume();

        } catch {

            // Browser may not require resume.
        }

        announceWelcome();

        playNext();

    }, [
        announceWelcome,
        playNext,
    ]);

    // ======================================
    // LOAD BROWSER VOICES
    // ======================================

    useEffect(() => {

        if (!supported) {
            return;
        }

        function refreshVoices() {

            const voices = getBrowserVoices();

            voicesRef.current = voices;

            setAvailableVoices(voices);
        }

        refreshVoices();

        window.speechSynthesis.addEventListener(
            "voiceschanged",
            refreshVoices
        );

        return () => {

            window.speechSynthesis.removeEventListener(
                "voiceschanged",
                refreshVoices
            );
        };

    }, [supported]);

    // ======================================
    // RESET ON ACCOUNT CHANGE
    // ======================================

    useEffect(() => {

        if (accountRef.current === accountId) {

            announceWelcome();

            return;
        }

        stopPlayback();

        accountRef.current = accountId;

        const nextEnabled =
            readEnabled(accountId);

        const nextProfile =
            readProfile(accountId);

        enabledRef.current = nextEnabled;

        selectedRef.current = nextProfile;

        historyRef.current =
            readHistory(accountId);

        firstObservationRef.current = true;

        sessionStartRef.current = Date.now();

        setEnabled(nextEnabled);

        setSelectedVoice(nextProfile);

        announceWelcome();

    }, [
        accountId,
        announceWelcome,
        stopPlayback,
    ]);

    // ======================================
    // USER INTERACTION
    // ======================================

    useEffect(() => {

        if (!supported) {
            return;
        }

        window.addEventListener(
            "pointerdown",
            unlockVoice,
            { passive: true }
        );

        window.addEventListener(
            "keydown",
            unlockVoice
        );

        if (
            navigator.userActivation?.hasBeenActive
        ) {
            unlockVoice();
        }

        return () => {

            window.removeEventListener(
                "pointerdown",
                unlockVoice
            );

            window.removeEventListener(
                "keydown",
                unlockVoice
            );
        };

    }, [
        supported,
        unlockVoice,
    ]);

    // ======================================
    // CLEANUP
    // ======================================

    useEffect(() => {

        return () => {

            stopPlayback();
        };

    }, [stopPlayback]);

    // ======================================
    // TOGGLE VOICE
    // ======================================

    const toggleVoice = useCallback(() => {

        const next =
            !enabledRef.current;

        enabledRef.current = next;

        setEnabled(next);

        writeStorage(
            enabledKey(accountId),
            next ? "on" : "off"
        );

        if (next) {

            unlockVoice();

        } else {

            stopPlayback();
        }

        return next;

    }, [
        accountId,
        unlockVoice,
        stopPlayback,
    ]);

    // ======================================
    // CHANGE VOICE PROFILE
    // ======================================

    const changeVoice = useCallback(profileId => {

        const profile =
            VOICE_PROFILES.find(
                value => value.id === profileId
            );

        if (!profile) {
            return;
        }

        selectedRef.current = profile.id;

        setSelectedVoice(profile.id);

        writeStorage(
            profileKey(accountId),
            profile.id
        );

    }, [accountId]);

    // ======================================
    // PREVIEW SELECTED VOICE
    // ======================================

    const previewVoice = useCallback(() => {

        if (
            !supported ||
            !enabledRef.current
        ) {
            return;
        }

        const profile =
            VOICE_PROFILES.find(
                value =>
                    value.id === selectedRef.current
            ) ||
            VOICE_PROFILES[0];

        unlockVoice();

        enqueueVoice(profile.preview);

    }, [
        supported,
        unlockVoice,
        enqueueVoice,
    ]);

    // ======================================
    // OBSERVE LIVE NOTIFICATIONS
    // ======================================

    const observeNotifications = useCallback(
        items => {

            if (
                !accountId ||
                accountRef.current !== accountId ||
                !Array.isArray(items)
            ) {
                return;
            }

            announceWelcome();

            const firstObservation =
                firstObservationRef.current;

            const messages = [];

            const orderedItems = [...items].sort(
                (first, second) =>
                    (getCreatedTime(first) || 0) -
                    (getCreatedTime(second) || 0)
            );

            for (const notification of orderedItems) {

                if (
                    !notification?.id ||
                    !isSupportedNotification(notification)
                ) {
                    continue;
                }

                const id = String(notification.id);

                if (historyRef.current.has(id)) {
                    continue;
                }

                historyRef.current.add(id);

                const type =
                    getNotificationType(notification);

                /*
                 * Never announce welcome on repeated
                 * login, page refresh or history loading.
                 *
                 * New account welcome is handled separately.
                 */

                if (type === "ACCOUNT_SIGNED_IN") {
                    continue;
                }

                const createdTime =
                    getCreatedTime(notification);

                /*
                 * Do not replay historical notifications.
                 */

                if (
                    createdTime !== null &&
                    createdTime <
                        sessionStartRef.current - 1500
                ) {
                    continue;
                }

                if (
                    firstObservation &&
                    createdTime === null
                ) {
                    continue;
                }

                if (notification.read === true) {
                    continue;
                }

                /*
                 * Newly created notifications,
                 * including ORDER_CANCELLED,
                 * use the same voice queue.
                 */

                const message =
                    getMessage(notification);

                if (message) {

                    messages.push(message);
                }
            }

            firstObservationRef.current = false;

            const retainedHistory =
                Array.from(historyRef.current)
                    .slice(-MAX_HISTORY_SIZE);

            historyRef.current =
                new Set(retainedHistory);

            saveHistory(
                accountId,
                historyRef.current
            );

            if (!enabledRef.current) {
                return;
            }

            messages.forEach(
                message => enqueueVoice(message)
            );

        },
        [
            accountId,
            announceWelcome,
            enqueueVoice,
        ]
    );

    // ======================================
    // PUBLIC HOOK INTERFACE
    // ======================================

    return {
        enabled,

        supported,

        selectedVoice,

        availableVoices,

        toggleVoice,

        changeVoice,

        previewVoice,

        unlockVoice,

        observeNotifications,
    };
}