import {
    useCallback,
    useEffect,
    useRef,
    useState,
} from "react";


const SOUND_KEY =
    "tomato_notification_sound";


// ==========================================
// SOUND PREFERENCE
// ==========================================

function getSoundPreference() {

    try {

        return (
            localStorage.getItem(
                SOUND_KEY
            ) !== "off"
        );

    } catch {

        return true;
    }
}


// ==========================================
// NOTIFICATION SOUND HOOK
// ==========================================

export function useNotificationChime() {

    const [enabled, setEnabled] =
        useState(getSoundPreference);

    const enabledRef =
        useRef(enabled);

    const contextRef =
        useRef(null);

    const lastPlayedRef =
        useRef(0);


    // ======================================
    // INITIALIZE AUDIO CONTEXT
    // ======================================

    const unlockAudio = useCallback(() => {

        try {

            const AudioContext =
                window.AudioContext ||
                window.webkitAudioContext;

            if (!AudioContext) {

                return;
            }

            if (
                !contextRef.current ||
                contextRef.current.state === "closed"
            ) {

                contextRef.current =
                    new AudioContext();
            }

            const context =
                contextRef.current;

            if (context.state === "suspended") {

                context.resume().catch(() => {});

            }

        } catch {

            // Notification UI still works
            // if audio is unavailable.

        }

    }, []);


    // ======================================
    // BROWSER AUDIO PERMISSION
    // ======================================

    useEffect(() => {

        document.addEventListener(

            "pointerdown",

            unlockAudio,

            { passive: true }

        );

        document.addEventListener(

            "keydown",

            unlockAudio

        );

        return () => {

            document.removeEventListener(

                "pointerdown",

                unlockAudio

            );

            document.removeEventListener(

                "keydown",

                unlockAudio

            );

            const context =
                contextRef.current;

            contextRef.current = null;

            if (
                context &&
                context.state !== "closed"
            ) {

                context.close().catch(() => {});
            }
        };

    }, [unlockAudio]);


    // ======================================
    // GENERATE SOFT TWO-TONE CHIME
    // ======================================

    const play = useCallback(() => {

        if (!enabledRef.current) {

            return;
        }

        const context =
            contextRef.current;

        if (
            !context ||
            context.state !== "running"
        ) {

            return;
        }

        const now = Date.now();

        // Prevent overlapping sounds during
        // bursts of notification events.
        if (
            now - lastPlayedRef.current < 500
        ) {

            return;
        }

        lastPlayedRef.current = now;

        try {

            const startTime =
                context.currentTime + 0.015;

            const masterGain =
                context.createGain();

            masterGain.gain.value = 0.16;

            masterGain.connect(
                context.destination
            );

            function createTone(
                frequency,
                delay,
                duration,
                volume
            ) {

                const oscillator =
                    context.createOscillator();

                const envelope =
                    context.createGain();

                const start =
                    startTime + delay;

                const end =
                    start + duration;

                oscillator.type = "sine";

                oscillator.frequency.setValueAtTime(

                    frequency,

                    start

                );

                // Soft attack.
                envelope.gain.setValueAtTime(

                    0.0001,

                    start

                );

                envelope.gain.exponentialRampToValueAtTime(

                    volume,

                    start + 0.025

                );

                // Smooth decay.
                envelope.gain.exponentialRampToValueAtTime(

                    0.0001,

                    end

                );

                oscillator.connect(envelope);

                envelope.connect(masterGain);

                oscillator.start(start);

                oscillator.stop(end + 0.02);

                oscillator.onended = () => {

                    oscillator.disconnect();

                    envelope.disconnect();
                };
            }

            // First tone: E5.
            createTone(

                659.25,

                0,

                0.26,

                0.65

            );

            // Second tone: B5.
            createTone(

                987.77,

                0.16,

                0.38,

                0.48

            );

            setTimeout(() => {

                masterGain.disconnect();

            }, 700);

        } catch {

            // Audio failure should never
            // interrupt notification handling.

        }

    }, []);


    // ======================================
    // ENABLE / DISABLE SOUND
    // ======================================

    const toggleSound = useCallback(() => {

        const next =
            !enabledRef.current;

        enabledRef.current = next;

        setEnabled(next);

        try {

            localStorage.setItem(

                SOUND_KEY,

                next ? "on" : "off"

            );

        } catch {

            // Preference remains available
            // during the current session.

        }

        if (next) {

            unlockAudio();

            const context =
                contextRef.current;

            if (context) {

                context.resume()
                    .then(() => play())
                    .catch(() => {});
            }
        }

    }, [unlockAudio, play]);


    return {

        enabled,

        play,

        toggleSound,

        unlockAudio,

    };
}