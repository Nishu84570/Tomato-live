import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";

import {
    ArrowRight,
    BrainCircuit,
    CalendarCheck,
    CheckCircle2,
    Coins,
    Gift,
    LoaderCircle,
    RefreshCw,
    ShoppingBag,
    Sparkles,
    Trophy,
    Wallet,
    X,
} from "lucide-react";

import api, { getApiError } from "../api/client";

import {
    fetchWallet,
    fetchWeeklyReward,
    claimDailyReward,
    claimWeeklyReward,
    getIndianDateKey,
} from "../api/wallet";

import { formatCoins } from "../api/checkout";

import WalletTransactionList from "../components/WalletTransactionList";
import ResetCountdown from "../components/ResetCountdown";

import "../styles/pages/WalletPage.css";
import "../styles/pages/WalletRewardStatus.css";

import "../styles/pages/WalletPremium.css";


// =====================================================
// ERROR HANDLER
// =====================================================

function errorMessage(error) {
    const message = getApiError(error);

    return typeof message === "string"
        ? message
        : error?.message || "Unable to complete request.";
}


// =====================================================
// COIN VALUE
// =====================================================

function CoinValue({ value, positive = false }) {
    return (
        <div className="wv2-value">
            <strong>
                {value == null
                    ? "—"
                    : `${positive ? "+" : ""}${formatCoins(value)}`}
            </strong>

            <span>TC</span>
        </div>
    );
}


// =====================================================
// TOTAL BALANCE KPI
// =====================================================

function BalanceCard({
    wallet,
    loading,
    busy,
    onRefresh,
}) {
    return (
        <section className="wv2-kpi wv2-balance">

            <div className="wv2-icon">
                <Wallet size={29} strokeWidth={1.8} />
            </div>

            <h2>Total coins</h2>

            <CoinValue value={wallet?.balance} />

            <p>Available wallet balance</p>

            <div className="wv2-card-bottom">

                <button
                    type="button"
                    className="wv2-button"
                    onClick={onRefresh}
                    disabled={loading || busy}
                >
                    <RefreshCw
                        size={16}
                        className={loading ? "wv2-spin" : ""}
                    />

                    Refresh balance
                </button>

            </div>

        </section>
    );
}


// =====================================================
// DAILY REWARD KPI
// =====================================================

function DailyRewardCard({
    daily,
    loading,
    busy,
    disabled,
    onClaim,
}) {
    const claimed = Boolean(daily?.claimed);

    return (
        <section className="wv2-kpi wv2-daily">

            <div className="wv2-icon">
                <CalendarCheck size={29} strokeWidth={1.8} />
            </div>

            <h2>Daily reward</h2>

            <CoinValue
                value={daily?.rewardAmount ?? 25}
                positive
            />

            <div className="wallet-reset-note">
                <ResetCountdown
                    period="daily"
                    label="Resets in"
                />
            </div>

            <div className="wv2-card-bottom">

                <button
                    type="button"
                    className={`wv2-button ${claimed ? "claimed" : ""}`}
                    disabled={disabled || claimed || !daily}
                    onClick={onClaim}
                >

                    {busy ? (
                        <LoaderCircle
                            size={17}
                            className="wv2-spin"
                        />
                    ) : claimed ? (
                        <CheckCircle2 size={17} />
                    ) : (
                        <Gift size={17} />
                    )}

                    {busy
                        ? "Claiming..."
                        : claimed
                            ? "Received today"
                            : loading
                                ? "Loading..."
                                : !daily
                                    ? "Reward unavailable"
                                    : "Claim daily reward"}

                </button>

            </div>

        </section>
    );
}


// =====================================================
// WEEKLY REWARD KPI
// =====================================================

function WeeklyRewardCard({
    weekly,
    loading,
    busy,
    disabled,
    onClaim,
}) {
    const claimed = Boolean(weekly?.claimed);

    const passed = Number(
        weekly?.passedQuizzes ?? 0
    );

    const required = Number(
        weekly?.requiredPassedQuizzes ?? 0
    );

    const progress = required > 0
        ? Math.min(
            100,
            Math.max(0, passed / required * 100)
        )
        : 0;

    return (
        <section className="wv2-kpi wv2-weekly">

            <div className="wv2-icon">
                <Trophy size={29} strokeWidth={1.8} />
            </div>

            <h2>Weekly reward</h2>

            <CoinValue
                value={weekly?.rewardAmount}
                positive
            />

            {weekly ? (
                <div className="wv2-progress">

                    <div className="wv2-progress-label">

                        <span>Weekly quiz progress</span>

                        <strong>
                            {passed}/{required}
                        </strong>

                    </div>

                    <div
                        className="wv2-progress-track"
                        role="progressbar"
                        aria-label="Weekly quiz progress"
                        aria-valuemin={0}
                        aria-valuemax={100}
                        aria-valuenow={Math.round(progress)}
                    >
                        <span
                            style={{
                                width: `${progress}%`,
                            }}
                        />
                    </div>

                </div>
            ) : (
                <p>
                    {loading
                        ? "Loading challenge..."
                        : "Weekly progress unavailable"}
                </p>
            )}

            <div className="wallet-reset-note">

                <ResetCountdown
                    period="weekly"
                    label="Resets in"
                />

            </div>

            <div className="wv2-card-bottom">

                <button
                    type="button"
                    className={`wv2-button ${claimed ? "claimed" : ""}`}
                    disabled={
                        disabled ||
                        claimed ||
                        !weekly?.eligibleToClaim
                    }
                    onClick={onClaim}
                >

                    {busy ? (
                        <LoaderCircle
                            size={17}
                            className="wv2-spin"
                        />
                    ) : claimed ? (
                        <CheckCircle2 size={17} />
                    ) : (
                        <Trophy size={17} />
                    )}

                    {busy
                        ? "Claiming..."
                        : claimed
                            ? "Received this week"
                            : weekly?.eligibleToClaim
                                ? "Claim weekly reward"
                                : weekly
                                    ? "Challenge in progress"
                                    : "Reward unavailable"}

                </button>

            </div>

        </section>
    );
}


// =====================================================
// WAYS TO EARN
// =====================================================

function EarningMethods({ weekly }) {
    return (
        <section className="wv2-methods">

            <div className="wv2-methods-heading">
                <Sparkles size={22} />
                <h2>Ways to earn</h2>
            </div>

            <div className="wv2-method-list">

                <div className="wv2-method-row">

                    <div className="wv2-method-icon purple">
                        <BrainCircuit size={22} />
                    </div>

                    <div className="wv2-method-info">

                        <h3>Daily quizzes</h3>

                        <p>
                            Easy, Medium and Hard.
                            Earn a coin for every correct answer.
                        </p>

                        <Link
                            to="/arena"
                            className="wv2-method-link"
                        >
                            Play quiz
                            <ArrowRight size={13} />
                        </Link>

                    </div>

                    <strong className="wv2-method-amount purple">
                        75 TC/day
                    </strong>

                </div>


                <div className="wv2-method-row">

                    <div className="wv2-method-icon green">
                        <CalendarCheck size={22} />
                    </div>

                    <div className="wv2-method-info">

                        <h3>Daily check-in</h3>

                        <p>
                            Collect your reward every day.
                        </p>

                    </div>

                    <strong className="wv2-method-amount green">
                        25 TC
                    </strong>

                </div>


                <div className="wv2-method-row">

                    <div className="wv2-method-icon gold">
                        <Trophy size={22} />
                    </div>

                    <div className="wv2-method-info">

                        <h3>Weekly challenge</h3>

                        <p>
                            Complete the qualifying quizzes
                            to unlock your weekly reward.
                        </p>

                    </div>

                    <strong className="wv2-method-amount gold">
                        {weekly
                            ? `${formatCoins(weekly.rewardAmount)} TC`
                            : "—"}
                    </strong>

                </div>


                <div className="wv2-method-row">

                    <div className="wv2-method-icon blue">
                        <Coins size={22} />
                    </div>

                    <div className="wv2-method-info">

                        <h3>Delivery cashback</h3>

                        <p>
                            Earn on eligible delivered orders.
                            Maximum 50 TC per order.
                        </p>

                    </div>

                    <strong className="wv2-method-amount blue">
                        2%
                    </strong>

                </div>


                <div className="wv2-method-row">

                    <div className="wv2-method-icon purple">
                        <Gift size={22} />
                    </div>

                    <div className="wv2-method-info">

                        <h3>Welcome bonus</h3>

                        <p>
                            One-time new customer reward.
                        </p>

                    </div>

                    <strong className="wv2-method-amount purple">
                        500 TC
                    </strong>

                </div>

            </div>

        </section>
    );
}


// =====================================================
// WALLET PAGE
// =====================================================

export default function WalletPage() {

    const [wallet, setWallet] = useState(null);
    const [daily, setDaily] = useState(null);
    const [weekly, setWeekly] = useState(null);

    const [loading, setLoading] = useState(true);
    const [busy, setBusy] = useState("");
    const [notice, setNotice] = useState("");

    const [loadError, setLoadError] = useState("");
    const [actionError, setActionError] = useState("");

    const [version, setVersion] = useState(0);

    const actionLock = useRef(false);
    const mounted = useRef(false);


    // =================================================
    // COMPONENT LIFECYCLE
    // =================================================

    useEffect(() => {
        mounted.current = true;

        return () => {
            mounted.current = false;
        };
    }, []);


    // =================================================
    // LOAD SERVER DATA
    // =================================================

    useEffect(() => {

        const controller = new AbortController();

        async function loadData() {

            setLoading(true);
            setLoadError("");

            const results = await Promise.allSettled([

                fetchWallet(controller.signal),

                api.get("/wallet/daily-check-in", {
                    signal: controller.signal,
                }).then(response => response.data),

                fetchWeeklyReward(controller.signal),

            ]);

            if (controller.signal.aborted) {
                return;
            }

            const errors = [];

            const handlers = [
                ["Wallet", setWallet],
                ["Daily reward", setDaily],
                ["Weekly reward", setWeekly],
            ];

            results.forEach((result, index) => {

                const [label, setter] = handlers[index];

                if (result.status === "fulfilled") {

                    setter(result.value);

                } else {

                    setter(null);

                    errors.push(
                        `${label}: ${errorMessage(result.reason)}`
                    );

                }

            });

            setLoadError(errors.join(" | "));
            setLoading(false);

        }

        loadData();

        return () => {
            controller.abort();
        };

    }, [version]);


    // =================================================
    // REFRESH REWARDS AFTER MIDNIGHT IST
    // =================================================

    useEffect(() => {

        let previousDay = getIndianDateKey();

        function checkDay() {

            const currentDay = getIndianDateKey();

            if (
                currentDay !== previousDay &&
                !actionLock.current
            ) {
                previousDay = currentDay;

                setVersion(value => value + 1);
            }

        }

        const timer = window.setInterval(
            checkDay,
            30000
        );

        window.addEventListener("focus", checkDay);

        return () => {

            window.clearInterval(timer);

            window.removeEventListener(
                "focus",
                checkDay
            );

        };

    }, []);


    // =================================================
    // SUCCESS NOTIFICATION
    // =================================================

    useEffect(() => {

        if (!notice) return;

        const timer = window.setTimeout(() => {
            setNotice("");
        }, 5000);

        return () => {
            window.clearTimeout(timer);
        };

    }, [notice]);


    function refreshWallet() {

        if (actionLock.current) return;

        setVersion(value => value + 1);

    }


    // =================================================
    // CLAIM REWARD
    // =================================================

    async function handleClaim(type) {

        if (
            actionLock.current ||
            loading ||
            !wallet
        ) return;

        if (
            type === "daily" &&
            (!daily || daily.claimed)
        ) return;

        if (
            type === "weekly" &&
            (!weekly?.eligibleToClaim || weekly.claimed)
        ) return;

        actionLock.current = true;

        setBusy(type);
        setNotice("");
        setActionError("");

        try {

            const transaction = type === "daily"
                ? await claimDailyReward()
                : await claimWeeklyReward();

            const expectedReason = type === "daily"
                ? "DAILY_CHECK_IN"
                : "WEEKLY_CHALLENGE";

            if (
                !transaction?.id ||
                transaction.reason !== expectedReason ||
                transaction.transactionType !== "CREDIT"
            ) {
                throw new Error(
                    "Reward confirmation could not be verified."
                );
            }

            if (!mounted.current) return;

            if (type === "daily") {

                setDaily(previous => ({
                    ...previous,
                    claimed: true,
                    day: transaction.referenceKey,
                }));

            } else {

                setWeekly(previous => ({
                    ...previous,
                    claimed: true,
                    eligibleToClaim: false,
                }));

            }

            setNotice(
                `${formatCoins(transaction.amount)} TC reward received in your wallet.`
            );

        } catch (error) {

            if (mounted.current) {

                setActionError(
                    errorMessage(error)
                );

            }

        } finally {

            actionLock.current = false;

            if (mounted.current) {

                setLoading(true);
                setBusy("");

                // Retrieve authoritative wallet balance.
                setVersion(value => value + 1);

            }

        }

    }


    const disabled =
        Boolean(busy) ||
        loading ||
        !wallet;


    // =================================================
    // PAGE UI
    // =================================================

    return (
        <main className="tomato-wallet-page wallet-v2">

            <header className="wv2-header">

                <h1>My wallet</h1>

                <Link
                    to="/"
                    className="wv2-order-link"
                >
                    <ShoppingBag size={17} />

                    <span>Order food</span>

                    <ArrowRight size={16} />
                </Link>

            </header>


            {notice && (

                <div
                    className="wv2-toast"
                    role="status"
                >

                    <div className="wv2-toast-icon">
                        <CheckCircle2 size={24} />
                    </div>

                    <div>
                        <strong>Reward received</strong>
                        <p>{notice}</p>
                    </div>

                    <button
                        type="button"
                        onClick={() => setNotice("")}
                        aria-label="Dismiss notification"
                    >
                        <X size={18} />
                    </button>

                </div>

            )}


            {loadError && (

                <div
                    className="wv2-error"
                    role="alert"
                >
                    {loadError}
                </div>

            )}


            {actionError && (

                <div
                    className="wv2-error"
                    role="alert"
                >
                    {actionError}
                </div>

            )}


            <div className="wv2-kpi-grid">

                <BalanceCard
                    wallet={wallet}
                    loading={loading}
                    busy={Boolean(busy)}
                    onRefresh={refreshWallet}
                />

                <DailyRewardCard
                    daily={daily}
                    loading={loading}
                    busy={busy === "daily"}
                    disabled={disabled}
                    onClaim={() => handleClaim("daily")}
                />

                <WeeklyRewardCard
                    weekly={weekly}
                    loading={loading}
                    busy={busy === "weekly"}
                    disabled={disabled}
                    onClaim={() => handleClaim("weekly")}
                />

            </div>


            <div className="wv2-content">

                <div className="wv2-history">

                    <WalletTransactionList
                        refreshVersion={version}
                    />

                </div>

                <aside className="wv2-sidebar">

                    <EarningMethods weekly={weekly} />

                </aside>

            </div>

        </main>
    );
}