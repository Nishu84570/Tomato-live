import {
    Sparkles,
    UserRound,
    Clock3,
    PackageCheck,
    CreditCard,
    ShieldCheck,
    AlertTriangle,
    Wrench,
    ChevronDown,
    Navigation,
} from "lucide-react";

import { Link } from "react-router-dom";

import {
    DELAY_REASON_LABELS,
    SUPPORT_TOOL_LABELS,
    SUPPORT_SOURCE_LABELS,
    formatSupportTime,
} from "../api/support";

import "../styles/components/SupportMessage.css";

function formatLabel(value) {
    if (!value) {
        return "Unavailable";
    }

    return String(value)
        .replaceAll("_", " ")
        .toLowerCase()
        .replace(/\b\w/g, (letter) =>
            letter.toUpperCase()
        );
}

function SupportFact({ icon: Icon, label, value }) {
    return (
        <div className="support-fact">
            <div className="support-fact-icon">
                <Icon size={19} />
            </div>

            <strong>{value}</strong>
            <span>{label}</span>
        </div>
    );
}

function AssistantDetails({ result }) {
    if (!result) {
        return null;
    }

    const tools = Array.isArray(result.tools_used)
        ? result.tools_used
        : [];

    const etaAvailable =
        typeof result.eta_minutes === "number" &&
        result.eta_minutes >= 0;

    const terminal =
        result.status === "DELIVERED" ||
        result.status === "CANCELLED";

    return (
        <div className="support-result">
            <div className="support-facts">
                <SupportFact
                    icon={PackageCheck}
                    label="Order status"
                    value={formatLabel(result.status)}
                />

                <SupportFact
                    icon={Clock3}
                    label="Estimated arrival"
                    value={
                        terminal
                            ? "Completed"
                            : etaAvailable
                                ? `${result.eta_minutes} min`
                                : "Unavailable"
                    }
                />

                <SupportFact
                    icon={CreditCard}
                    label="Payment"
                    value={formatLabel(
                        result.payment_status
                    )}
                />
            </div>

            {result.delay_reason && (
                <div
                    className={`support-assessment ${
                        result.delay_detected
                            ? "assessment-warning"
                            : "assessment-neutral"
                    }`}
                >
                    {result.delay_detected ? (
                        <AlertTriangle size={20} />
                    ) : (
                        <ShieldCheck size={20} />
                    )}

                    <div>
                        <strong>
                            {DELAY_REASON_LABELS[
                                result.delay_reason
                            ] ||
                                formatLabel(
                                    result.delay_reason
                                )}
                        </strong>

                        {result.evidence && (
                            <p>{result.evidence}</p>
                        )}
                    </div>
                </div>
            )}

            <details className="support-tool-details">
                <summary>
                    <Wrench size={16} />

                    <span>
                        Executed tools ({tools.length})
                    </span>

                    <ChevronDown
                        size={16}
                        className="support-tool-chevron"
                    />
                </summary>

                <div className="support-tool-list">
                    {tools.map((tool) => (
                        <div
                            className="support-tool-item"
                            key={tool}
                        >
                            <ShieldCheck size={16} />

                            <div>
                                <strong>
                                    {SUPPORT_TOOL_LABELS[
                                        tool
                                    ] || tool}
                                </strong>

                                <code>{tool}</code>
                            </div>
                        </div>
                    ))}

                    <div className="support-source">
                        Execution source:

                        <strong>
                            {SUPPORT_SOURCE_LABELS[
                                result.source
                            ] || formatLabel(result.source)}
                        </strong>
                    </div>
                </div>
            </details>

            {result.order_id && (
                <Link
                    to={`/orders/${result.order_id}/track`}
                    className="support-tracking-link"
                >
                    <Navigation size={16} />

                    View order tracking
                </Link>
            )}

            {result.observed_at && (
                <span className="support-observed">
                    Data checked at{" "}
                    {formatSupportTime(
                        result.observed_at
                    )}
                </span>
            )}
        </div>
    );
}

export default function SupportMessage({ message }) {
    const assistant = message.role === "assistant";

    return (
        <article
            className={`support-message ${
                assistant
                    ? "support-message-assistant"
                    : "support-message-user"
            }`}
        >
            <div className="support-message-avatar">
                {assistant ? (
                    <Sparkles size={20} />
                ) : (
                    <UserRound size={20} />
                )}
            </div>

            <div className="support-message-content">
                <div className="support-message-meta">
                    <strong>
                        {assistant
                            ? "Tomato AI"
                            : "You"}
                    </strong>

                    <time>
                        {formatSupportTime(
                            message.createdAt
                        )}
                    </time>
                </div>

                <div className="support-message-bubble">
                    <p className="support-message-text">
                        {message.text}
                    </p>

                    {assistant && (
                        <AssistantDetails
                            result={message.result}
                        />
                    )}
                </div>
            </div>
        </article>
    );
}