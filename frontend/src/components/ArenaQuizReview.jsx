import { Link } from "react-router-dom";

import {
    ArrowRight,
    CheckCircle2,
    Clock3,
    Coins,
    Trophy,
    XCircle,
} from "lucide-react";

import { formatCoins } from "../api/checkout";


// =====================================================
// INDIVIDUAL QUESTION REVIEW
// =====================================================

function ReviewQuestion({
    question,
    expired,
}) {

    const answered =
        question.recorded &&
        Number.isInteger(question.selectedIndex);

    const correct =
        answered &&
        question.selectedIndex === question.correctIndex;


    const badgeVariant = expired
        ? "neutral"
        : !question.recorded || !answered
            ? "neutral"
            : correct
                ? "correct"
                : "incorrect";


    const badgeLabel = expired
        ? "Not submitted"
        : !question.recorded
            ? "Answer not recorded"
            : !answered
                ? "Unanswered"
                : correct
                    ? "Correct"
                    : "Incorrect";


    const options = Array.isArray(question.options)
        ? question.options
        : [];


    return (
        <article className="qa-review-question">

            <div className="qa-question-heading">

                <span>
                    Question {question.position}
                </span>

                <span
                    className={`qa-review-badge ${badgeVariant}`}
                >
                    {badgeLabel}
                </span>

            </div>


            <h3>
                {question.question}
            </h3>


            <div className="qa-review-options">

                {options.map((option, index) => {

                    const isCorrect =
                        index === question.correctIndex;

                    const isSelected =
                        answered &&
                        index === question.selectedIndex;

                    const variant = isCorrect
                        ? "correct"
                        : isSelected
                            ? "incorrect"
                            : "";

                    return (
                        <div
                            key={index}
                            className={`qa-review-option ${variant}`}
                        >

                            <div className="qa-option-letter">

                                {String.fromCharCode(65 + index)}

                            </div>


                            <span className="qa-option-text">

                                {option}

                            </span>


                            {isCorrect && (

                                <span className="qa-option-tag">

                                    <CheckCircle2 size={16} />

                                    Correct answer

                                </span>

                            )}


                            {isSelected && (

                                <span className="qa-option-tag">

                                    {!isCorrect && (
                                        <XCircle size={16} />
                                    )}

                                    Your answer

                                </span>

                            )}

                        </div>
                    );

                })}

            </div>

        </article>
    );

}


// =====================================================
// COMPLETE READ-ONLY QUIZ RESULT
// =====================================================

export default function ArenaQuizReview({ review }) {

    if (!review) {
        return (
            <div className="qa-empty">

                <XCircle size={42} />

                <h2>Result unavailable</h2>

                <p>
                    Refresh the challenge to retrieve your result.
                </p>

            </div>
        );
    }


    const expired =
        review.status === "EXPIRED";

    const questions = Array.isArray(review.questions)
        ? review.questions
        : [];

    const totalQuestions =
        review.totalQuestions ?? questions.length;

    const correctAnswers =
        Number(review.correctAnswers ?? 0);

    const reward =
        review.reward ?? 0;

    const answeredCount = questions.filter(
        question =>
            question.recorded &&
            Number.isInteger(question.selectedIndex)
    ).length;

    const incorrect = Math.max(
        0,
        answeredCount - correctAnswers
    );

    const unanswered = Math.max(
        0,
        questions.length - answeredCount
    );


    return (
        <div className="qa-review">


            {/* RESULT HEADING */}

            <div className="qa-result-top">

                <div className="qa-result-icon">

                    {expired ? (
                        <Clock3 size={36} />
                    ) : (
                        <Trophy size={36} />
                    )}

                </div>


                <h2>
                    {expired
                        ? "Challenge expired"
                        : "Challenge completed"}
                </h2>


                <p>

                    {review.difficulty} challenge

                    {" · "}

                    {totalQuestions} questions

                </p>

            </div>


            {/* RESULT STATISTICS */}

            <div className="qa-result-stats">

                <div className="qa-correct-stat">

                    <strong>
                        {correctAnswers}/{totalQuestions}
                    </strong>

                    <span>
                        Correct answers
                    </span>

                </div>


                <div className="qa-incorrect-stat">

                    <strong>
                        {expired
                            ? "0"
                            : review.answersRecorded
                                ? incorrect
                                : "—"}
                    </strong>

                    <span>
                        Incorrect answers
                    </span>

                </div>


                <div className="qa-reward-stat">

                    <strong>
                        +{formatCoins(reward)} TC
                    </strong>

                    <span>
                        Reward earned
                    </span>

                </div>

            </div>


            {/* COMPLETION INFORMATION */}

            {expired ? (

                <div className="qa-alert">

                    The quiz expired without a confirmed submission.

                    {" "}

                    You can review all questions and correct answers
                    below. No reward was earned.

                </div>

            ) : review.answersRecorded ? (

                <p className="qa-result-unanswered">

                    {unanswered} unanswered questions

                </p>

            ) : (

                <div className="qa-alert">

                    Your score and reward are saved.

                    {" "}

                    Individual answers were not recorded
                    for this previous submission.

                </div>

            )}


            {/* READ ONLY ANSWER REVIEW */}

            <h2 className="qa-review-title">

                Answer review

            </h2>


            {questions.length > 0 ? (

                <div className="qa-review-list">

                    {questions.map(question => (

                        <ReviewQuestion
                            key={question.id}
                            question={question}
                            expired={expired}
                        />

                    ))}

                </div>

            ) : (

                <div className="qa-alert">

                    No review questions were found.

                </div>

            )}


            {/* WALLET NAVIGATION */}

            <Link
                to="/wallet"
                className="qa-primary"
            >

                <Coins size={18} />

                View wallet

                <ArrowRight size={17} />

            </Link>

        </div>
    );

}