import {
    useCallback,
    useEffect,
    useRef,
    useState,
} from "react";

const SOUND_STORAGE_KEY =
    "tomato-notification-sound";

function readSoundPreference() {
    try {
        return (
            localStorage.getItem(
                SOUND_STORAGE_KEY
            ) !== "off"
        );
    } catch {
        return true;
    }
}

function createAudioContext() {
    const AudioContextClass =
        window.AudioContext ||
        window.webkitAudioContext;

    if (!AudioContextClass) {
        return null;
    }

    try {
        return new AudioContextClass();
    } catch {
        return null;
    }
}

export default function useNotificationSound() {
    const [soundEnabled, setSoundEnabled] =
        useState(readSoundPreference);

    const enabledRef =
        useRef(soundEnabled);

    const contextRef =
        useRef(null);

    const nextToneAtRef =
        useRef(0);

    const unlockAudio = useCallback(() => {
        if (!contextRef.current) {
            contextRef.current =
                createAudioContext();
        }

        const context =
            contextRef.current;

        if (
            context?.state ===
            "suspended"
        ) {
            context.resume().catch(
                () => {}
            );
        }
    }, []);

    useEffect(() => {
        window.addEventListener(
            "pointerdown",
            unlockAudio,
            {
                passive: true,
            }
        );

        window.addEventListener(
            "keydown",
            unlockAudio
        );

        if (
            navigator.userActivation
                ?.hasBeenActive
        ) {
            unlockAudio();
        }

        return () => {
            window.removeEventListener(
                "pointerdown",
                unlockAudio
            );

            window.removeEventListener(
                "keydown",
                unlockAudio
            );

            const context =
                contextRef.current;

            contextRef.current = null;

            nextToneAtRef.current = 0;

            if (
                context &&
                context.state !== "closed"
            ) {
                context.close().catch(
                    () => {}
                );
            }
        };
    }, [unlockAudio]);

    const toggleSound = useCallback(() => {
        const next =
            !enabledRef.current;

        enabledRef.current = next;

        setSoundEnabled(next);

        try {
            localStorage.setItem(
                SOUND_STORAGE_KEY,
                next ? "on" : "off"
            );
        } catch {
            // Continue without persistence.
        }

        if (next) {
            unlockAudio();
        }
    }, [unlockAudio]);

    const playNotificationSound =
        useCallback(() => {
            if (!enabledRef.current) {
                return false;
            }

            const context =
                contextRef.current;

            if (
                !context ||
                context.state !== "running"
            ) {
                return false;
            }

            const now =
                context.currentTime;

            // Prevent multiple sounds piling up
            // when events arrive together.

            if (
                now <
                nextToneAtRef.current
            ) {
                return false;
            }

            nextToneAtRef.current =
                now + 0.45;

            function playTone(
                frequency,
                start,
                duration,
                volume
            ) {
                const oscillator =
                    context.createOscillator();

                const gain =
                    context.createGain();

                oscillator.type = "sine";

                oscillator.frequency.setValueAtTime(
                    frequency,
                    start
                );

                gain.gain.setValueAtTime(
                    0.001,
                    start
                );

                gain.gain.exponentialRampToValueAtTime(
                    volume,
                    start + 0.025
                );

                gain.gain.exponentialRampToValueAtTime(
                    0.001,
                    start + duration
                );

                oscillator.connect(gain);

                gain.connect(
                    context.destination
                );

                oscillator.onended = () => {
                    oscillator.disconnect();
                    gain.disconnect();
                };

                oscillator.start(start);

                oscillator.stop(
                    start + duration + 0.01
                );
            }

            try {
                playTone(
                    660,
                    now,
                    0.18,
                    0.09
                );

                playTone(
                    880,
                    now + 0.12,
                    0.24,
                    0.07
                );

                return true;
            } catch {
                return false;
            }
        }, []);

    return {
        soundEnabled,

        toggleSound,

        playNotificationSound,
    };
}