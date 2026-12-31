import { useEffect, useRef } from "react";

import {
    ArrowRight,
    Bike,
    CreditCard,
    Gamepad2,
    Globe,
    LockKeyhole,
    Mail,
    ShieldCheck,
    Sparkles,
    Wallet,
    X,
} from "lucide-react";

import "../styles/pages/WorldSelection.css";

const REAL_WORLD_ENABLED =
    import.meta.env.VITE_REAL_WORLD_ENABLED === "true";

export default function WorldSelectionModal({
    onClose,
    onSelect,
}) {

    const dialogRef = useRef(null);

    useEffect(() => {

        const dialog = dialogRef.current;

        if (dialog && !dialog.open) {
            dialog.showModal();
        }

        return () => {
            if (dialog?.open) {
                dialog.close();
            }
        };

    }, []);

    return (
        <dialog
            ref={dialogRef}
            className="tw-world-dialog"
            aria-labelledby="tw-world-title"
            aria-describedby="tw-world-description"
            onCancel={(event) => {
                event.preventDefault();
                onClose();
            }}
        >
            <div className="tw-world-content">

                <button
                    type="button"
                    className="tw-world-close"
                    aria-label="Close world selection"
                    onClick={onClose}
                >
                    <X size={22} />
                </button>

                <div className="tw-world-heading">

                    <div className="tw-world-logo">
                        <Globe size={28} />
                        <Sparkles size={18} />
                    </div>

                    <h2 id="tw-world-title">
                        Choose your world
                    </h2>

                    <p id="tw-world-description">
                        One Tomato. Two extraordinary experiences.
                    </p>

                </div>

                <div className="tw-world-grid">

                    <button
                        type="button"
                        className="tw-world-card tw-world-virtual"
                        onClick={() => onSelect("VIRTUAL")}
                    >
                        <span className="tw-world-scene tw-scene-virtual"
      aria-hidden="true">

    <span className="tw-planet">🪐</span>
    <span className="tw-robot">🤖</span>
    <span className="tw-coin">🪙</span>
    <span className="tw-console">🎮</span>
    <span className="tw-stars">✦</span>

</span>

                        <span className="tw-world-name">
                            Virtual World
                        </span>

                        <span className="tw-world-subtitle">
                            Experience Tomato without spending real money.
                        </span>

                        <span className="tw-world-features">

                            <span>
                                <Wallet size={19} />
                                Tomato Coins
                            </span>

                            <span>
                                <Sparkles size={19} />
                                AI Arena and rewards
                            </span>

                            <span>
                                <Bike size={19} />
                                Simulated deliveries
                            </span>

                            <span>
                                <ShieldCheck size={19} />
                                No real money required
                            </span>

                        </span>

                        <span className="tw-world-action">
                            Enter Virtual World
                            <ArrowRight size={19} />
                        </span>

                    </button>

                    <button
                        type="button"
                        className="tw-world-card tw-world-real"
                        disabled={!REAL_WORLD_ENABLED}
                        onClick={() => onSelect("REAL")}
                    >
                        <span className="tw-world-scene tw-scene-real"
      aria-hidden="true">

    <img
        src={`${import.meta.env.BASE_URL}food/margherita.jpg`}
        alt=""
    />

    <span className="tw-scene-overlay" />

    <span className="tw-food">🍕</span>
    <span className="tw-rider">🛵</span>
    <span className="tw-payment">💳</span>

</span>

                        <span className="tw-world-name">
                            Real World
                        </span>

                        <span className="tw-world-subtitle">
                            Experience secure food ordering and payments.
                        </span>

                        <span className="tw-world-features">

                            <span>
                                <Mail size={19} />
                                Verified email account
                            </span>

                            <span>
                                <CreditCard size={19} />
                                Secure payment checkout
                            </span>

                            <span>
                                <Bike size={19} />
                                Real delivery experience
                            </span>

                            <span>
                                <ShieldCheck size={19} />
                                Payment protection
                            </span>

                        </span>

                        <span className="tw-world-action">
                            {REAL_WORLD_ENABLED
                                ? "Enter Real World"
                                : "Coming soon"}

                            {REAL_WORLD_ENABLED
                                ? <ArrowRight size={19} />
                                : <LockKeyhole size={18} />}
                        </span>

                    </button>

                </div>

                <p className="tw-world-footer">
                    Choose the world you want to explore
                    with your Tomato account.
                </p>

            </div>
        </dialog>
    );
}
