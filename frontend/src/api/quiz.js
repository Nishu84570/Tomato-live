import api from "./client";

export const QUIZ_QUESTION_COUNT = 25;

export const QUIZ_DIFFICULTIES = [

    {
        value: "EASY",
        label: "Easy",
        minutes: 15,
        reward: 25
    },

    {
        value: "MEDIUM",
        label: "Medium",
        minutes: 10,
        reward: 25
    },

    {
        value: "HARD",
        label: "Hard",
        minutes: 5,
        reward: 25
    }
];


// =============================================
// VALIDATE SERVER RESPONSE
// =============================================

function validateAttempt(attempt) {

    if (
        !attempt?.attemptId ||

        !QUIZ_DIFFICULTIES.some(
            level => level.value === attempt.difficulty
        ) ||

        !["OPEN", "SUBMITTED", "EXPIRED"].includes(
            attempt.status
        ) ||

        !Number.isFinite(
            Date.parse(attempt.expiresAt)
        ) ||

        (
            attempt.status === "OPEN" &&

            (
                !Array.isArray(attempt.questions) ||

                attempt.questions.length !== QUIZ_QUESTION_COUNT
            )
        )
    ) {

        throw new Error(
            "Invalid quiz attempt returned by server."
        );
    }

    return attempt;
}


// =============================================
// FETCH ALL DAILY ATTEMPTS
// =============================================

export async function fetchTodayQuizzes(signal) {

    const response = await api.get(
        "/rewards/quiz/today/all",
        { signal }
    );

    if (!Array.isArray(response.data)) {

        throw new Error(
            "Invalid daily quiz response."
        );
    }

    return response.data.map(validateAttempt);
}


// =============================================
// START SELECTED DIFFICULTY
// =============================================

export async function startDailyQuiz(difficulty) {

    const response = await api.post(

        "/rewards/quiz/start",

        { difficulty }
    );

    const attempt = validateAttempt(
        response.data
    );

    if (attempt.difficulty !== difficulty) {

        throw new Error(
            "Server returned a different quiz level."
        );
    }

    return attempt;
}


// =============================================
// SUBMIT ANSWERS
// =============================================

export async function submitQuizAnswers(
    attemptId,
    answers
) {

    const response = await api.post(

        `/rewards/quiz/${encodeURIComponent(attemptId)}/submit`,

        { answers }
    );

    const result = response.data;

    if (

        result?.attemptId !== attemptId ||

        !Number.isInteger(result.correctAnswers) ||

        result.correctAnswers < 0 ||

        result.correctAnswers > QUIZ_QUESTION_COUNT ||

        result.totalQuestions !== QUIZ_QUESTION_COUNT ||

        Number(result.reward) !== result.correctAnswers
    ) {

        throw new Error(
            "Invalid quiz result returned by server."
        );
    }

    return result;
}


// =============================================
// DEADLINE BASED TIMER
// =============================================

export function getRemainingSeconds(
    expiresAt,
    now = Date.now()
) {

    const expiry = Date.parse(expiresAt);

    if (!Number.isFinite(expiry)) {
        return 0;
    }

    return Math.max(

        0,

        Math.ceil(
            (expiry - now) / 1000
        )
    );
}


export function formatQuizTimer(seconds) {

    const minutes = Math.floor(seconds / 60);

    const remaining = seconds % 60;

    return (

        String(minutes).padStart(2, "0") +

        ":" +

        String(remaining).padStart(2, "0")
    );
}


// =============================================
// DERIVE CURRENT ATTEMPT STATUS
// =============================================

export function getAttemptStatus(
    attempt,
    now = Date.now()
) {

    if (!attempt) {

        return "AVAILABLE";
    }

    if (

        attempt.status === "OPEN" &&

        getRemainingSeconds(
            attempt.expiresAt,
            now
        ) === 0
    ) {

        return "EXPIRED";
    }

    return attempt.status;
}