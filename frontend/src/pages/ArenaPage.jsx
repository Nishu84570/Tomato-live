import {
    useEffect,
    useRef,
    useState,
} from "react";

import {
    ArrowRight,
    CheckCircle2,
    Clock3,
    Coins,
    Flame,
    Leaf,
    LoaderCircle,
    RefreshCw,
    X,
    XCircle,
    Zap,
} from "lucide-react";

import { useAuth } from "../context/AuthContext";

import api, { getApiError } from "../api/client";

import { formatCoins } from "../api/checkout";

import QuizSession from "../components/QuizSession";
import ResetCountdown from "../components/ResetCountdown";
import ArenaQuizReview from "../components/ArenaQuizReview";

import "../styles/pages/ArenaPage.css";
import "../styles/pages/QuizEnhancements.css";
import "../styles/pages/ArenaPremium.css";
import "../styles/pages/ArenaKpiAlignment.css";


// =====================================================
// CONFIGURATION
// =====================================================

const LEVELS = [
    {
        value: "EASY",
        label: "Easy",
        duration: 15,
        Icon: Leaf,
    },
    {
        value: "MEDIUM",
        label: "Medium",
        duration: 10,
        Icon: Zap,
    },
    {
        value: "HARD",
        label: "Hard",
        duration: 5,
        Icon: Flame,
    },
];


function errorMessage(error) {

    const message = getApiError(error);

    return typeof message === "string"
        ? message
        : error?.message || "Unable to complete request.";

}


// =====================================================
// TIMER HELPERS
// =====================================================

function remainingSeconds(
    expiresAt,
    now = Date.now()
) {

    const expiry = Date.parse(expiresAt);

    if (!Number.isFinite(expiry)) {
        return null;
    }

    return Math.max(
        0,
        Math.ceil((expiry - now) / 1000)
    );

}


function formatTimer(seconds) {

    if (
        seconds == null ||
        !Number.isFinite(seconds)
    ) {
        return "--:--";
    }

    const minutes = String(
        Math.floor(seconds / 60)
    ).padStart(2, "0");

    const remainder = String(
        seconds % 60
    ).padStart(2, "0");

    return `${minutes}:${remainder}`;

}


function effectiveStatus(attempt, now) {

    if (!attempt) {
        return "AVAILABLE";
    }

    if (
        attempt.status === "OPEN" &&
        remainingSeconds(attempt.expiresAt, now) === 0
    ) {
        return "EXPIRED";
    }

    return attempt.status;

}


// =====================================================
// KPI CARD
// =====================================================

function ArenaKpi({
    Icon,
    label,
    value,
    variant,
}) {

    return (
        <section className={`qa-kpi ${variant}`}>

            <div className="qa-kpi-icon">

                <Icon
                    size={29}
                    strokeWidth={1.8}
                />

            </div>

            <h2>{label}</h2>

            <strong>{value}</strong>

        </section>
    );

}


// =====================================================
// CHALLENGE LEVEL CARD
// =====================================================

function LevelCard({
    level,
    attempt,
    disabled,
    onOpen,
    now,
}) {

    const Icon = level.Icon;

    const status = effectiveStatus(
        attempt,
        now
    );

    const seconds = status === "OPEN"
        ? remainingSeconds(
            attempt?.expiresAt,
            now
        )
        : null;


    const labels = {
        AVAILABLE: "Available",
        OPEN: "In progress",
        SUBMITTED: "Completed",
        EXPIRED: "Time expired",
    };


    const buttonLabels = {
        AVAILABLE: "Start challenge",
        OPEN: "Resume challenge",
        SUBMITTED: "View result",
        EXPIRED: "View result",
    };


    return (
        <section
            className={`qa-level qa-${level.value.toLowerCase()}`}
        >

            <div className="qa-level-top">

                <div className="qa-level-icon">

                    <Icon
                        size={29}
                        strokeWidth={1.8}
                    />

                </div>

                <span
                    className={`qa-status qa-status-${status.toLowerCase()}`}
                >
                    {labels[status] || status}
                </span>

            </div>


            <h2>{level.label}</h2>

            <p>Arithmetic & general knowledge</p>


            <div className="qa-level-stats">

                <div>
                    <strong>25</strong>
                    <span>Questions</span>
                </div>

                <div>
                    <strong>{level.duration} min</strong>
                    <span>Duration</span>
                </div>

                <div>
                    <strong>25 TC</strong>
                    <span>Max reward</span>
                </div>

            </div>


            {status === "OPEN" && (

                <div
                    className={`qa-live-countdown ${
                        seconds !== null &&
                        seconds <= 60
                            ? "urgent"
                            : ""
                    }`}
                >

                    <div className="qa-countdown-heading">

                        <Clock3 size={17} />

                        <span>Time remaining</span>

                        <strong>
                            {formatTimer(seconds)}
                        </strong>

                    </div>


                    <div className="qa-countdown-track">

                        <span
                            style={{
                                width: `${
                                    seconds === null
                                        ? 0
                                        : Math.min(
                                            100,
                                            seconds /
                                            (level.duration * 60)
                                            * 100
                                        )
                                }%`,
                            }}
                        />

                    </div>

                </div>

            )}


            <div className="qa-level-note">

                {status === "SUBMITTED" && (

                    <>
                        <CheckCircle2 size={15} />

                        {attempt.score}/25 correct

                        {" · +"}

                        {formatCoins(
                            attempt.earnedReward ?? 0
                        )} TC
                    </>

                )}

                {status === "EXPIRED" && (

                    <>
                        <Clock3 size={15} />

                        Review questions and correct answers.
                    </>

                )}

            </div>


            <button
                type="button"
                className="qa-level-button"
                disabled={disabled}
                onClick={() =>
                    onOpen(
                        level,
                        attempt
                            ? {
                                ...attempt,
                                status,
                            }
                            : null
                    )
                }
            >

                {buttonLabels[status] || "View attempt"}

                <ArrowRight size={18} />

            </button>

        </section>
    );

}


// =====================================================
// QUIZ MODAL
// =====================================================

function QuizModal({
    title,
    busy,
    onClose,
    children,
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
            className="qa-dialog qa-large-dialog"
            aria-labelledby="qa-dialog-title"
            onCancel={event => {

                event.preventDefault();

                if (!busy) {

                    onClose();

                }

            }}
        >

            <header className="qa-dialog-header">

                <h2 id="qa-dialog-title">

                    {title}

                </h2>

                <button
                    type="button"
                    className="qa-close"
                    aria-label="Close quiz popup"
                    disabled={busy}
                    onClick={onClose}
                >

                    <X size={21} />

                </button>

            </header>


            <div className="qa-dialog-body">

                {children}

            </div>

        </dialog>
    );

}


// =====================================================
// MAIN ARENA PAGE
// =====================================================

export default function ArenaPage() {

    const { user } = useAuth();

    const [dashboard, setDashboard] = useState(null);
    const [loading, setLoading] = useState(true);
    const [version, setVersion] = useState(0);

    const [error, setError] = useState("");
    const [modalError, setModalError] = useState("");

    const [busy, setBusy] = useState(false);
    const [modal, setModal] = useState(null);
    const [now, setNow] = useState(Date.now);

    const actionLock = useRef(false);
    const mounted = useRef(true);
    const restoreChecked = useRef(false);

    const activeQuizKey =
        `tomato_active_quiz_${user.id}`;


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
    // ACTIVE QUIZ STORAGE
    // =================================================

    function saveActiveQuiz(attempt) {

        try {

            sessionStorage.setItem(
                activeQuizKey,
                JSON.stringify({
                    attemptId: attempt.attemptId,
                    difficulty: attempt.difficulty,
                })
            );

        } catch {

            // Browser storage may be unavailable.

        }

    }


    function clearActiveQuiz() {

        try {

            sessionStorage.removeItem(
                activeQuizKey
            );

        } catch {

            // Browser storage may be unavailable.

        }

    }


    function clearSubmittedAnswers(attemptId) {

        try {

            sessionStorage.removeItem(
                `tomato_quiz_${user.id}_${attemptId}`
            );

            sessionStorage.removeItem(
                `tomato_quiz_${user.id}_${attemptId}_index`
            );

        } catch {

            // Browser storage may be unavailable.

        }

    }


    // =================================================
    // LIVE TIMER
    // =================================================

    useEffect(() => {

        const updateClock = () => {

            setNow(Date.now());

        };

        const timer = window.setInterval(
            updateClock,
            1000
        );

        window.addEventListener(
            "focus",
            updateClock
        );

        return () => {

            window.clearInterval(timer);

            window.removeEventListener(
                "focus",
                updateClock
            );

        };

    }, []);


    // =================================================
    // LOAD DAILY CHALLENGE DASHBOARD
    // =================================================

    useEffect(() => {

        const controller = new AbortController();

        setLoading(true);
        setError("");

        api.get(
            "/rewards/quiz/review-dashboard",
            {
                signal: controller.signal,
            }
        )
            .then(response => {

                if (!controller.signal.aborted) {

                    setDashboard(response.data);

                }

            })
            .catch(exception => {

                if (!controller.signal.aborted) {

                    setError(
                        errorMessage(exception)
                    );

                }

            })
            .finally(() => {

                if (!controller.signal.aborted) {

                    setLoading(false);

                }

            });

        return () => controller.abort();

    }, [version, user.id]);


    function refreshDashboard() {

        setVersion(value => value + 1);

    }


    useEffect(() => {

        const timer = window.setInterval(() => {

            if (!actionLock.current) {

                setVersion(value => value + 1);

            }

        }, 30000);

        return () => {

            window.clearInterval(timer);

        };

    }, []);


    // =================================================
    // LOAD SUBMITTED OR EXPIRED RESULT
    // =================================================

    async function loadReview(attemptId) {

        const response = await api.get(
            `/rewards/quiz/${encodeURIComponent(attemptId)}/review`
        );

        const review = response.data;


        if (review?.attemptId !== attemptId) {

            throw new Error(
                "Invalid quiz review response."
            );

        }


        if (!Array.isArray(review.questions)) {

            throw new Error(
                "Quiz review questions are unavailable."
            );

        }


        if (!mounted.current) {

            return;

        }


        // The server has confirmed the quiz can be reviewed.
        // Clear resume data only after successful confirmation.

        clearActiveQuiz();

        clearSubmittedAnswers(attemptId);


        setModal({
            kind: "review",
            attemptId,
            review,
        });

    }


    // =================================================
    // START, RESUME OR REVIEW QUIZ
    // =================================================

    async function openLevel(
        level,
        existingAttempt
    ) {

        if (actionLock.current) {

            return;

        }


        actionLock.current = true;

        setBusy(true);
        setModalError("");

        setModal({
            kind: "loading",
            title: level.label + " challenge",
        });


        try {

            const existingStatus = effectiveStatus(
                existingAttempt,
                Date.now()
            );


            // Submitted and expired attempts both have
            // a read-only review.

            if (
                existingAttempt?.attemptId &&
                (
                    existingStatus === "SUBMITTED" ||
                    existingStatus === "EXPIRED"
                )
            ) {

                await loadReview(
                    existingAttempt.attemptId
                );

                return;

            }


            // Start a new attempt or resume an active one.

            const response = await api.post(
                "/rewards/quiz/start",
                {
                    difficulty: level.value,
                },
                {
                    timeout: 60000,
                }
            );

            const attempt = response.data;


            if (!attempt?.attemptId) {

                throw new Error(
                    "Invalid quiz attempt response."
                );

            }


            if (!mounted.current) {

                return;

            }


            // Never replace an existing attempt silently.

            if (
                existingAttempt?.attemptId &&
                attempt.attemptId !== existingAttempt.attemptId
            ) {

                clearActiveQuiz();

                throw new Error(
                    "The previous quiz attempt is no longer available."
                );

            }


            if (
                attempt.status === "SUBMITTED" ||
                attempt.status === "EXPIRED" ||
                (
                    attempt.status === "OPEN" &&
                    remainingSeconds(
                        attempt.expiresAt
                    ) === 0
                )
            ) {

                await loadReview(
                    attempt.attemptId
                );

            } else if (attempt.status === "OPEN") {

                saveActiveQuiz(attempt);

                setModal({
                    kind: "quiz",
                    title: level.label + " challenge",
                    attempt,
                });

            } else {

                throw new Error(
                    "This quiz attempt is unavailable."
                );

            }

        } catch (exception) {

            if (mounted.current) {

                setModalError(
                    errorMessage(exception)
                );

                setModal({
                    kind: "error",
                    title: level.label + " challenge",
                });

            }

        } finally {

            actionLock.current = false;

            if (mounted.current) {

                setBusy(false);

                refreshDashboard();

            }

        }

    }


    // =================================================
    // RESTORE ACTIVE QUIZ AFTER PAGE REFRESH
    // =================================================

    useEffect(() => {

        if (
            !dashboard ||
            restoreChecked.current
        ) {

            return;

        }


        restoreChecked.current = true;


        try {

            const saved = sessionStorage.getItem(
                activeQuizKey
            );


            if (!saved) {

                return;

            }


            const activeQuiz = JSON.parse(saved);


            const existingAttempt =
                dashboard.attempts?.find(
                    attempt =>
                        attempt.attemptId ===
                        activeQuiz.attemptId &&
                        attempt.difficulty ===
                        activeQuiz.difficulty
                );


            if (!existingAttempt) {

                clearActiveQuiz();

                return;

            }


            const level = LEVELS.find(
                item =>
                    item.value === activeQuiz.difficulty
            );


            if (!level) {

                clearActiveQuiz();

                return;

            }


            const status = effectiveStatus(
                existingAttempt,
                Date.now()
            );


            openLevel(
                level,
                {
                    ...existingAttempt,
                    status,
                }
            );

        } catch {

            clearActiveQuiz();

        }

    }, [dashboard, activeQuizKey]);


    // =================================================
    // SUBMIT QUIZ
    // =================================================

    async function handleSubmit(answers) {

        if (
            actionLock.current ||
            modal?.kind !== "quiz"
        ) {

            return;

        }


        const attempt = modal.attempt;

        actionLock.current = true;

        setBusy(true);
        setModalError("");

        let submissionConfirmed = false;


        try {

            const response = await api.post(
                `/rewards/quiz/${encodeURIComponent(
                    attempt.attemptId
                )}/submit-reviewed`,
                {
                    answers,
                }
            );


            if (
                response.data?.attemptId !==
                attempt.attemptId
            ) {

                throw new Error(
                    "Invalid submission confirmation."
                );

            }


            submissionConfirmed = true;


            clearActiveQuiz();

            clearSubmittedAnswers(
                attempt.attemptId
            );


            if (!mounted.current) {

                return;

            }


            await loadReview(
                attempt.attemptId
            );

        } catch (exception) {

            if (mounted.current) {

                setModalError(
                    errorMessage(exception)
                );


                if (submissionConfirmed) {

                    setModal({
                        kind: "reviewError",
                        attemptId: attempt.attemptId,
                    });

                }

            }

        } finally {

            actionLock.current = false;

            if (mounted.current) {

                setBusy(false);

                refreshDashboard();

            }

        }

    }


    // =================================================
    // RETRY RESULT
    // =================================================

    async function retryReview(attemptId) {

        if (actionLock.current) {

            return;

        }


        actionLock.current = true;

        setBusy(true);
        setModalError("");


        try {

            await loadReview(attemptId);

        } catch (exception) {

            if (mounted.current) {

                setModalError(
                    errorMessage(exception)
                );

            }

        } finally {

            actionLock.current = false;

            if (mounted.current) {

                setBusy(false);

            }

        }

    }


    // =================================================
    // REFRESH CURRENT QUIZ
    // =================================================

    function refreshCurrentQuiz() {

        const attempt = modal?.attempt;

        const level = LEVELS.find(
            item =>
                item.value === attempt?.difficulty
        );


        if (level && attempt) {

            openLevel(
                level,
                {
                    ...attempt,
                    status: effectiveStatus(
                        attempt,
                        Date.now()
                    ),
                }
            );

        } else {

            refreshDashboard();

        }

    }


    // =================================================
    // CLOSE POPUP
    // =================================================

    function closeModal() {

        if (actionLock.current) {

            return;

        }


        clearActiveQuiz();

        setModal(null);
        setModalError("");

        refreshDashboard();

    }


    const attempts =
        dashboard?.attempts || [];


    // =================================================
    // PAGE UI
    // =================================================

    return (
        <main className="qa-page">

            <header className="qa-header">

                <h1>Daily challenges</h1>

                <button
                    type="button"
                    className="qa-refresh"
                    disabled={busy || loading}
                    onClick={refreshDashboard}
                >

                    <RefreshCw
                        size={17}
                        className={
                            loading ? "qa-spin" : ""
                        }
                    />

                    Refresh

                </button>

            </header>


            {/* SUMMARY KPI CARDS */}

            <div className="qa-summary">

                <ArenaKpi
                    Icon={Coins}
                    label="Earned today"
                    value={
                        dashboard
                            ? `${formatCoins(
                                dashboard.earnedToday
                            )} / 75 TC`
                            : "—"
                    }
                    variant="green"
                />


                <ArenaKpi
                    Icon={CheckCircle2}
                    label="Levels completed"
                    value={
                        dashboard
                            ? `${dashboard.levelsCompleted ?? 0} / 3`
                            : "—"
                    }
                    variant="purple"
                />


                <ArenaKpi
                    Icon={Clock3}
                    label="Time remaining to complete quizzes"
                    value={
                        <ResetCountdown
                            period="daily"
                        />
                    }
                    variant="gold"
                />

            </div>


            {/* ERROR */}

            {error && (

                <div
                    className="qa-alert"
                    role="alert"
                >

                    {error}

                </div>

            )}


            {/* DAILY CHALLENGES */}

            {loading && !dashboard ? (

                <div className="qa-loading">

                    <LoaderCircle
                        size={30}
                        className="qa-spin"
                    />

                    Loading daily challenges...

                </div>

            ) : (

                <div className="qa-level-grid">

                    {LEVELS.map(level => (

                        <LevelCard
                            key={level.value}
                            level={level}
                            attempt={
                                attempts.find(
                                    attempt =>
                                        attempt.difficulty ===
                                        level.value
                                )
                            }
                            now={now}
                            disabled={
                                busy ||
                                !dashboard
                            }
                            onOpen={openLevel}
                        />

                    ))}

                </div>

            )}


            <p className="qa-rule">

                Each level has one attempt per day.
                Closing the quiz does not pause its timer.

            </p>


            {/* QUIZ AND RESULT POPUP */}

            {modal && (

                <QuizModal
                    title={
                        modal.kind === "review" ||
                        modal.kind === "reviewError"
                            ? "Quiz result"
                            : modal.title || "Daily challenge"
                    }
                    busy={busy}
                    onClose={closeModal}
                >

                    {modalError && (

                        <div
                            className="qa-alert"
                            role="alert"
                        >

                            {modalError}

                        </div>

                    )}


                    {modal.kind === "loading" && (

                        <div className="qa-loading">

                            <LoaderCircle
                                size={32}
                                className="qa-spin"
                            />

                            Loading challenge...

                        </div>

                    )}


                    {modal.kind === "quiz" && (

                        <QuizSession
                            key={modal.attempt.attemptId}
                            attempt={modal.attempt}
                            customerId={user.id}
                            submitting={busy}
                            onSubmit={handleSubmit}
                            onRefresh={refreshCurrentQuiz}
                        />

                    )}


                    {modal.kind === "review" && (

                        <ArenaQuizReview
                            review={modal.review}
                        />

                    )}


                    {modal.kind === "reviewError" && (

                        <div className="qa-empty">

                            <CheckCircle2 size={42} />

                            <h2>Quiz submitted</h2>

                            <p>

                                Your submission is recorded.
                                Reload your result.

                            </p>

                            <button
                                type="button"
                                className="qa-primary"
                                disabled={busy}
                                onClick={() =>
                                    retryReview(modal.attemptId)
                                }
                            >

                                <RefreshCw size={17} />

                                Reload result

                            </button>

                        </div>

                    )}


                    {modal.kind === "error" && (

                        <div className="qa-empty">

                            <XCircle size={40} />

                            <h2>Challenge unavailable</h2>

                            <button
                                type="button"
                                className="qa-primary"
                                onClick={closeModal}
                            >

                                Close

                            </button>

                        </div>

                    )}

                </QuizModal>

            )}

        </main>
    );

}