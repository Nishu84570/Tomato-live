import { useEffect, useState } from "react";
import {
    Wallet, TrendingUp, RotateCcw,
    CircleDollarSign, RefreshCw, AlertCircle
} from "lucide-react";

import {
    ResponsiveContainer, BarChart, Bar, Cell,
    XAxis, YAxis, CartesianGrid, Tooltip
} from "recharts";

import api, { getApiError } from "../api/client";
import "../styles/components/FinanceAnalytics.css";

const periods = [
    ["DAILY", "Daily"],
    ["WEEKLY", "Weekly"],
    ["MONTHLY", "Monthly"],
    ["YEARLY", "Yearly"]
];

const formatter = new Intl.NumberFormat("en-IN", {
    maximumFractionDigits: 2
});

function money(value) {
    return value == null
        ? "Unavailable"
        : `${formatter.format(Number(value))} TC`;
}

function FinanceCard({ icon: Icon, label, value, detail, tone }) {
    return (
        <article className={`finance-card finance-${tone}`}>
            <Icon size={23} />
            <span>{label}</span>
            <strong>{value}</strong>
            <small>{detail}</small>
        </article>
    );
}

export function FinancePeriodSelector({ period, onChange }) {
    return (
        <div className="finance-periods admin-period-selector"
             role="group" aria-label="Operations analytics period">

            {periods.map(([key, label]) => (
                <button
                    key={key}
                    type="button"
                    aria-pressed={period === key}
                    className={period === key ? "selected" : ""}
                    onClick={() => onChange(key)}
                >
                    {label}
                </button>
            ))}
        </div>
    );
}

export default function FinanceAnalytics({ refreshVersion, period }) {
    const [records, setRecords] = useState([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");
    const [retry, setRetry] = useState(0);
    const [updatedAt, setUpdatedAt] = useState(null);

    useEffect(() => {
        const controller = new AbortController();

        setLoading(true);
        setError("");

        api.get("/ops/finance", {
            signal: controller.signal
        }).then(({ data }) => {
            if (controller.signal.aborted) return;

            setRecords(data);
            setUpdatedAt(new Date());
        }).catch(exception => {
            if (!controller.signal.aborted) {
                setError(
                    getApiError(exception) ||
                    "Unable to load financial analytics."
                );
            }
        }).finally(() => {
            if (!controller.signal.aborted) {
                setLoading(false);
            }
        });

        return () => controller.abort();
    }, [refreshVersion, retry]);

    const selected = records.find(item => item.period === period);

    const chart = selected ? [
        {
            name: "Gross revenue",
            amount: Number(selected.grossRevenue),
            color: "#34d399"
        },
        {
            name: "Refunds",
            amount: Number(selected.refunds),
            color: "#fb7185"
        },
        {
            name: "Net revenue",
            amount: Number(selected.netRevenue),
            color: Number(selected.netRevenue) < 0
                ? "#fb7185" : "#818cf8"
        }
    ] : [];

    return (
        <section className="operations-panel finance-panel">
            <div className="finance-heading">
                <div>
                    <h2>Financial analytics</h2>
                    <p>Virtual economy · Calendar periods (IST)</p>
                </div>

                <div className="finance-heading-actions">
                    {updatedAt && (
                        <small className="finance-updated">
                            Updated {updatedAt.toLocaleTimeString("en-IN", {
                                timeZone: "Asia/Kolkata"
                            })} IST
                        </small>
                    )}

                    <button
                    type="button"
                    className="finance-refresh"
                    disabled={loading}
                    onClick={() => setRetry(n => n + 1)}
                    aria-label="Refresh financial analytics"
                >
                    <RefreshCw size={17} />
                    Refresh
                </button>
                </div>
            </div>



            {loading && <p role="status">Updating financial data...</p>}

            {error && (
                <div className="finance-notice" role="alert">
                    <AlertCircle size={18} />
                    {error}
                    {selected && " Showing the last successful result."}
                </div>
            )}

            {selected && (
                <>
                    <div className="finance-grid">
                        <FinanceCard
                            icon={Wallet}
                            label="Gross revenue"
                            value={money(selected.grossRevenue)}
                            detail={`${selected.paidOrders} paid orders`}
                            tone="green"
                        />

                        <FinanceCard
                            icon={RotateCcw}
                            label="Refunds"
                            value={money(selected.refunds)}
                            detail={`${selected.refundedOrders} refunded orders`}
                            tone="red"
                        />

                        <FinanceCard
                            icon={TrendingUp}
                            label="Net revenue"
                            value={money(selected.netRevenue)}
                            detail="Payments minus refunds"
                            tone={Number(selected.netRevenue) < 0
                                ? "red" : "purple"}
                        />

                        <FinanceCard
                            icon={CircleDollarSign}
                            label="Profit / Loss"
                            value={selected.profitLoss == null ? "Not tracked" : money(selected.profitLoss)}
                            detail={selected.expenseDataAvailable
                                ? "After recorded expenses"
                                : "Expenses not recorded"}
                            tone="gold"
                        />
                    </div>

                    <div className="finance-chart">
                        <ResponsiveContainer width="100%" height={205}>
                            <BarChart data={chart}
                                margin={{ top: 15, right: 12, left: 0, bottom: 5 }}>
                                <CartesianGrid
                                    stroke="var(--ad-border)"
                                    vertical={false}
                                    strokeDasharray="4 5"
                                />
                                <XAxis
                                    dataKey="name"
                                    tick={{ fill: "var(--ad-muted)", fontSize: 11 }}
                                    axisLine={false}
                                    tickLine={false}
                                />
                                <YAxis
                                    tick={{ fill: "var(--ad-muted)", fontSize: 11 }}
                                    tickFormatter={n => formatter.format(n)}
                                    axisLine={false}
                                    tickLine={false}
                                />
                                <Tooltip
                                    formatter={value => [money(value), "Value"]}
                                    contentStyle={{
                                        background: "var(--ad-card)",
                                        color: "var(--ad-text)",
                                        border: "1px solid var(--ad-border)",
                                        borderRadius: 12
                                    }}
                                    labelStyle={{ color: "var(--ad-text)" }}
                                    itemStyle={{ color: "var(--ad-text)" }}
                                    cursor={false}
                                />
                                <Bar dataKey="amount" radius={[7, 7, 0, 0]}
                                    maxBarSize={85}
                                    isAnimationActive={false}>
                                    {chart.map(item => (
                                        <Cell key={item.name} fill={item.color} />
                                    ))}
                                </Bar>
                            </BarChart>
                        </ResponsiveContainer>
                    </div>


                </>
            )}
        </section>
    );
}