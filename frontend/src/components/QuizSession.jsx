import {
    useEffect,
    useRef,
    useState,
} from "react";

import {
    ArrowLeft,
    ArrowRight,
    Check,
    CheckCircle2,
    Circle,
    Clock3,
    LoaderCircle,
    RefreshCw,
    Send,
    ShieldCheck,
    X,
} from "lucide-react";

import "../styles/components/QuizSession.css";

// =====================================================
// CONFIGURATION
// =====================================================

const LEVEL_DURATION = {
    EASY: 900,
    MEDIUM: 600,
    HARD: 300,
};

// =====================================================
// TIMER HELPERS
// =====================================================

function parseTimestamp(value) {

    if (typeof value !== "string") {
        return null;
    }

    const timestamp = Date.parse(value);

    return Number.isFinite(timestamp)
        ? timestamp
        : null;
}

function remainingTime(
    expiresAt,
    now = Date.now()
) {

    const expiry = parseTimestamp(expiresAt);

    if (expiry === null) {
        return null;
    }

    return Math.max(
        0,
        Math.ceil((expiry - now) / 1000)
    );
}

function formatTimer(seconds) {

    if (
        seconds === null ||
        !Number.isFinite(seconds)
    ) {

        return "--:--";

    }

    return (
        String(
            Math.floor(seconds / 60)
        ).padStart(2, "0") +

        ":" +

        String(
            seconds % 60
        ).padStart(2, "0")
    );
}

function isValidAnswer(answer) {

    return Number.isInteger(answer) &&
        answer >= 0 &&
        answer <= 3;
}

// =====================================================
// RESTORE SAVED ANSWERS
// =====================================================

function readSavedAnswers(
    storageKey,
    questions
) {

    try {

        const stored = JSON.parse(
            sessionStorage.getItem(storageKey) || "{}"
        );

        if (
            !stored ||
            typeof stored !== "object" ||
            Array.isArray(stored)
        ) {

            return {};

        }

        const result = {};

        for (const question of questions) {

            if (
                question?.id &&
                isValidAnswer(stored[question.id])
            ) {

                result[question.id] =
                    stored[question.id];

            }

        }

        return result;

    } catch {

        return {};

    }
}

// =====================================================
// RESTORE CURRENT QUESTION NUMBER
// =====================================================

function readSavedIndex(
    storageKey,
    questionCount
) {

    try {

        const savedIndex = Number(
            sessionStorage.getItem(
                `${storageKey}_index`
            ) || 0
        );

        if (
            Number.isInteger(savedIndex) &&
            savedIndex >= 0 &&
            savedIndex < questionCount
        ) {

            return savedIndex;

        }

        return 0;

    } catch {

        return 0;

    }
}

// =====================================================
// SUBMISSION CONFIRMATION POPUP
// =====================================================

function SubmitConfirmation({
    answered,
    total,
    submitting,
    onCancel,
    onConfirm,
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
            className="qz-confirm-dialog"
            aria-labelledby="qz-confirm-title"
            onCancel={event => {

                event.preventDefault();

                event.stopPropagation();

                if (!submitting) {

                    onCancel();

                }

            }}
        >

            <button
                type="button"
                className="qz-confirm-close"
                aria-label="Cancel submission"
                disabled={submitting}
                onClick={onCancel}
            >

                <X size={20} />

            </button>

            <div className="qz-confirm-icon">

                <ShieldCheck size={34} />

            </div>

            <h2 id="qz-confirm-title">

                Submit quiz?

            </h2>

            <div className="qz-confirm-stats">

                <div className="answered">

                    <strong>{answered}</strong>

                    <span>Answered</span>

                </div>

                <div className="unanswered">

                    <strong>

                        {total - answered}

                    </strong>

                    <span>Unanswered</span>

                </div>

            </div>

            <p>

                You will receive 1 Tomato Coin for each
                correct answer. Unanswered questions
                will receive zero coins.

            </p>

            <p className="qz-confirm-note">

                Once submitted, your answers cannot be changed.

            </p>

            <div className="qz-confirm-actions">

                <button
                    type="button"
                    className="qz-button secondary"
                    disabled={submitting}
                    onClick={onCancel}
                >

                    Continue quiz

                </button>

                <button
                    type="button"
                    className="qz-button primary"
                    disabled={submitting}
                    onClick={onConfirm}
                >

                    {submitting
                        ? "Submitting..."
                        : "Confirm submission"}

                </button>

            </div>

        </dialog>
    );
}

// =====================================================
// MAIN QUIZ SESSION
// =====================================================

export default function QuizSession({
    attempt,
    customerId,
    submitting = false,
    onSubmit,
    onRefresh,
}) {

    const questions = Array.isArray(attempt?.questions)

        ? attempt.questions

        : [];

    const storageKey =
        `tomato_quiz_${customerId}_${attempt?.attemptId}`;

    // =================================================
    // RESTORE PREVIOUS ANSWERS
    // =================================================

    const [answers, setAnswers] = useState(() =>

        readSavedAnswers(
            storageKey,
            questions
        )

    );

    // Restore the exact question number after refresh.

    const [index, setIndex] = useState(() =>

        readSavedIndex(
            storageKey,
            questions.length
        )

    );

    const [now, setNow] =
        useState(Date.now);

    const [confirming, setConfirming] =
        useState(false);

    const [storageWarning, setStorageWarning] =
        useState(false);

    // =================================================
    // LIVE DEADLINE TIMER
    // =================================================

    useEffect(() => {

        function updateClock() {

            setNow(Date.now());

        }

        updateClock();

        const timer = window.setInterval(
            updateClock,
            500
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

    }, [attempt?.expiresAt]);

    // =================================================
    // SAVE ANSWERS
    // =================================================

    useEffect(() => {

        if (!attempt?.attemptId || !customerId) {

            return;

        }

        try {

            sessionStorage.setItem(
                storageKey,
                JSON.stringify(answers)
            );

        } catch {

            setStorageWarning(true);

        }

    }, [
        answers,
        storageKey,
        attempt?.attemptId,
        customerId,
    ]);

    // =================================================
    // SAVE CURRENT QUESTION
    // =================================================

    useEffect(() => {

        if (!attempt?.attemptId || !customerId) {

            return;

        }

        try {

            sessionStorage.setItem(
                `${storageKey}_index`,
                String(index)
            );

        } catch {

            setStorageWarning(true);

        }

    }, [
        index,
        storageKey,
        attempt?.attemptId,
        customerId,
    ]);

    // =================================================
    // QUIZ STATUS
    // =================================================

    const seconds = remainingTime(
        attempt?.expiresAt,
        now
    );

    const timerInvalid =
        seconds === null;

    const expired =
        seconds === 0 ||
        attempt?.status !== "OPEN";

    const unavailable =
        submitting ||
        expired ||
        timerInvalid;

    const start = parseTimestamp(
        attempt?.startedAt
    );

    const expiry = parseTimestamp(
        attempt?.expiresAt
    );

    const duration =
        start !== null &&
        expiry !== null &&
        expiry > start

            ? (expiry - start) / 1000

            : LEVEL_DURATION[attempt?.difficulty] || 900;

    const timerProgress = timerInvalid

        ? 0

        : Math.min(
            100,
            Math.max(
                0,
                seconds / duration * 100
            )
        );

    const validQuestions =
        questions.length === 25 &&

        questions.every(question =>

            Boolean(question.id) &&

            typeof question.question === "string" &&

            Array.isArray(question.options) &&

            question.options.length === 4

        ) &&

        new Set(
            questions.map(question => question.id)
        ).size === questions.length;

    const currentIndex = Math.max(
        0,
        Math.min(
            index,
            questions.length - 1
        )
    );

    const question = questions[currentIndex];

    const answeredCount = questions.filter(
        item => isValidAnswer(
            answers[item.id]
        )
    ).length;

    const remainingCount =
        questions.length - answeredCount;

    const answerProgress =
        questions.length > 0

            ? answeredCount /
                questions.length * 100

            : 0;

    // =================================================
    // VALIDATE EDITING
    // =================================================

    function canEdit() {

        const remaining = remainingTime(
            attempt?.expiresAt
        );

        return !unavailable &&
            remaining !== null &&
            remaining > 0;
    }

    // =================================================
    // SELECT ANSWER
    // =================================================

    function selectAnswer(answerIndex) {

        if (
            !question ||
            !canEdit() ||
            !isValidAnswer(answerIndex)
        ) {

            return;

        }

        setAnswers(previous => ({

            ...previous,

            [question.id]: answerIndex,

        }));
    }

    // =================================================
    // CLEAR ANSWER
    // =================================================

    function clearAnswer() {

        if (!question || !canEdit()) {

            return;

        }

        setAnswers(previous => {

            const next = {
                ...previous,
            };

            delete next[question.id];

            return next;

        });
    }

    // =================================================
    // QUESTION NAVIGATION
    // =================================================

    function goToQuestion(nextIndex) {

        if (
            !submitting &&
            nextIndex >= 0 &&
            nextIndex < questions.length
        ) {

            setIndex(nextIndex);

        }
    }

    // =================================================
    // SUBMIT PARTIAL OR COMPLETE QUIZ
    // =================================================

    function submitQuiz() {

        if (
            !canEdit() ||
            !validQuestions ||
            typeof onSubmit !== "function"
        ) {

            return;

        }

        const submission = {};

        // Send only answered questions.

        for (const item of questions) {

            const value = answers[item.id];

            if (isValidAnswer(value)) {

                submission[item.id] = value;

            }

        }

        setConfirming(false);

        onSubmit(submission);
    }

    // =================================================
    // INCOMPLETE QUESTIONS RESPONSE
    // =================================================

    if (!validQuestions || !question) {

        return (
            <section className="qz-session">

                <div className="qz-empty">

                    <ShieldCheck size={45} />

                    <h2>Quiz unavailable</h2>

                    <p>

                        The server returned an incomplete quiz.

                    </p>

                    <button
                        type="button"
                        className="qz-button primary"
                        onClick={onRefresh}
                    >

                        <RefreshCw size={17} />

                        Reload challenge

                    </button>

                </div>

            </section>
        );
    }

    // =================================================
    // QUIZ INTERFACE
    // =================================================

    return (
        <section className="qz-session">

            <header className="qz-topbar">

                <div className="qz-session-heading">

                    <span className="qz-difficulty">

                        {attempt.difficulty}

                    </span>

                    <h2>

                        Question {currentIndex + 1}

                        <span>

                            {" "}of {questions.length}

                        </span>

                    </h2>

                </div>

                <div
                    className={`qz-timer ${
                        seconds !== null &&
                        seconds <= 60
                            ? "urgent"
                            : ""
                    }`}
                    role="timer"
                    aria-label="Remaining quiz time"
                >

                    <Clock3 size={21} />

                    <div>

                        <span>Time remaining</span>

                        <strong>

                            {formatTimer(seconds)}

                        </strong>

                    </div>

                </div>

            </header>

            {/* Timer progress */}

            <div
                className="qz-time-progress"
                role="progressbar"
                aria-label="Remaining time"
                aria-valuemin={0}
                aria-valuemax={100}
                aria-valuenow={
                    Math.round(timerProgress)
                }
            >

                <span
                    className={
                        seconds !== null &&
                        seconds <= 60
                            ? "urgent"
                            : ""
                    }
                    style={{
                        width: `${timerProgress}%`,
                    }}
                />

            </div>

            {/* Answer progress */}

            <div className="qz-progress-heading">

                <span>

                    {answeredCount} of 25 answered

                </span>

                <strong>

                    {Math.round(answerProgress)}%

                </strong>

            </div>

            <div
                className="qz-answer-progress"
                role="progressbar"
                aria-label="Questions answered"
                aria-valuemin={0}
                aria-valuemax={25}
                aria-valuenow={answeredCount}
            >

                <span
                    style={{
                        width: `${answerProgress}%`,
                    }}
                />

            </div>

            {/* Timer warning */}

            {(expired || timerInvalid) && (

                <div
                    className="qz-warning"
                    role="alert"
                >

                    <Clock3 size={18} />

                    {timerInvalid

                        ? "Quiz time could not be verified."

                        : "Quiz time has expired."}

                    <button
                        type="button"
                        onClick={onRefresh}
                        disabled={submitting}
                    >

                        Refresh status

                    </button>

                </div>

            )}

            {/* Question workspace */}

            <div className="qz-workspace">

                <div className="qz-question-panel">

                    <div className="qz-question-top">

                        <span>

                            Question {currentIndex + 1}

                        </span>

                        {isValidAnswer(
                            answers[question.id]
                        ) && (

                            <span className="qz-answered-label">

                                <CheckCircle2 size={14} />

                                Answered

                            </span>

                        )}

                    </div>

                    <div
                        className="qz-question"
                        key={question.id}
                    >

                        <h3 id="qz-current-question">

                            {question.question}

                        </h3>

                        <div
                            className="qz-options"
                            role="group"
                            aria-labelledby="qz-current-question"
                        >

                            {question.options.map(
                                (option, optionIndex) => {

                                    const selected =
                                        answers[question.id] ===
                                        optionIndex;

                                    return (

                                        <button
                                            key={optionIndex}
                                            type="button"
                                            className={`qz-option ${
                                                selected
                                                    ? "selected"
                                                    : ""
                                            }`}
                                            disabled={unavailable}
                                            aria-pressed={selected}
                                            onClick={() =>
                                                selectAnswer(
                                                    optionIndex
                                                )
                                            }
                                        >

                                            <span
                                                className="qz-option-letter"
                                            >

                                                {String.fromCharCode(
                                                    65 + optionIndex
                                                )}

                                            </span>

                                            <span
                                                className="qz-option-text"
                                            >

                                                {option}

                                            </span>

                                            {selected ? (

                                                <CheckCircle2
                                                    size={21}
                                                    className="qz-option-indicator"
                                                />

                                            ) : (

                                                <Circle
                                                    size={21}
                                                    className="qz-option-indicator"
                                                />

                                            )}

                                        </button>

                                    );
                                }
                            )}

                        </div>

                    </div>

                    {/* Navigation buttons */}

                    <div className="qz-question-actions">

                        <button
                            type="button"
                            className="qz-button secondary"
                            disabled={
                                currentIndex === 0 ||
                                submitting
                            }
                            onClick={() =>
                                goToQuestion(
                                    currentIndex - 1
                                )
                            }
                        >

                            <ArrowLeft size={16} />

                            Previous

                        </button>

                        <button
                            type="button"
                            className="qz-clear-button"
                            disabled={
                                unavailable ||
                                !isValidAnswer(
                                    answers[question.id]
                                )
                            }
                            onClick={clearAnswer}
                        >

                            Clear answer

                        </button>

                        {currentIndex <
                            questions.length - 1 ? (

                            <button
                                type="button"
                                className="qz-button primary"
                                disabled={submitting}
                                onClick={() =>
                                    goToQuestion(
                                        currentIndex + 1
                                    )
                                }
                            >

                                Next

                                <ArrowRight size={16} />

                            </button>

                        ) : (

                            <button
                                type="button"
                                className="qz-button primary"
                                disabled={unavailable}
                                onClick={() =>
                                    setConfirming(true)
                                }
                            >

                                Finish

                                <Check size={16} />

                            </button>

                        )}

                    </div>

                </div>

                {/* Question navigator */}

                <aside className="qz-navigator">

                    <h3>Question navigator</h3>

                    <div className="qz-number-grid">

                        {questions.map((item, position) => (

                            <button
                                key={item.id}
                                type="button"
                                className={`qz-number ${
                                    isValidAnswer(
                                        answers[item.id]
                                    )
                                        ? "answered"
                                        : ""
                                } ${
                                    position === currentIndex
                                        ? "current"
                                        : ""
                                }`}
                                aria-label={
                                    `Question ${position + 1}, ${
                                        isValidAnswer(
                                            answers[item.id]
                                        )
                                            ? "answered"
                                            : "unanswered"
                                    }`
                                }
                                aria-current={
                                    position === currentIndex
                                        ? "step"
                                        : undefined
                                }
                                disabled={submitting}
                                onClick={() =>
                                    goToQuestion(position)
                                }
                            >

                                {position + 1}

                            </button>

                        ))}

                    </div>

                    <div className="qz-legend">

                        <div>

                            <span className="qz-dot answered" />

                            Answered

                            <strong>

                                {answeredCount}

                            </strong>

                        </div>

                        <div>

                            <span className="qz-dot unanswered" />

                            Unanswered

                            <strong>

                                {remainingCount}

                            </strong>

                        </div>

                        <div>

                            <span className="qz-dot current" />

                            Current question

                        </div>

                    </div>

                    <button
                        type="button"
                        className="qz-submit-button"
                        disabled={unavailable}
                        onClick={() =>
                            setConfirming(true)
                        }
                    >

                        {submitting ? (

                            <LoaderCircle
                                size={17}
                                className="qz-spin"
                            />

                        ) : (

                            <Send size={17} />

                        )}

                        {submitting

                            ? "Submitting..."

                            : "Submit quiz"}

                    </button>

                </aside>

            </div>

            {/* Separate confirmation popup */}

            {confirming &&
                !expired &&
                !timerInvalid && (

                    <SubmitConfirmation
                        answered={answeredCount}
                        total={questions.length}
                        submitting={submitting}
                        onCancel={() =>
                            setConfirming(false)
                        }
                        onConfirm={submitQuiz}
                    />

                )}

            {storageWarning && (

                <p className="qz-storage-warning">

                    Local answer recovery is unavailable.
                    Avoid refreshing before submission.

                </p>

            )}

            <div className="qz-footer">

                <ShieldCheck size={15} />

                Each correct answer earns 1 Tomato Coin.

            </div>

        </section>
    );
}