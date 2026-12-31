import {
    Package,
    ShoppingBag,
    Bike,
    Clock3,
    Users,
    ChefHat,
    CircleCheck,
    AlertTriangle,
    Activity,
    Wallet,
    CreditCard,
    RotateCcw,
    Navigation,
    Layers3,
} from "lucide-react";

import {
    BarChart,
    Bar,
    Cell,
    XAxis,
    YAxis,
    CartesianGrid,
    ResponsiveContainer,
    Tooltip,
} from "recharts";

import {
    formatNumber,
    formatPercentage,
    formatDuration,
    formatOperationsLabel,
    getOrderStatusData,
} from "../api/operations";

import "../styles/components/OperationsWidgets.css";

export function KpiCard({
    icon: Icon,
    label,
    value,
    description,
    tone = "green",
}) {
    return (
        <article
            className={`operations-kpi operations-tone-${tone}`}
        >
            <div className="operations-kpi-icon">
                <Icon size={25} strokeWidth={1.8} />
            </div>

            <strong className="operations-kpi-value">
                {value}
            </strong>

            <h3>{label}</h3>

            {description && (
                <p>{description}</p>
            )}
        </article>
    );
}

export function OperationsKpis({
    overview,
    dispatch,
    delays,
}) {
    const totalCompleted =
        overview.deliveredOrders +
        overview.cancelledOrders;

    const cards = [
        {
            icon: Package,
            label: "Total orders",
            value: formatNumber(
                overview.totalOrders
            ),
            description: `${formatNumber(
                overview.ordersToday
            )} created today`,
            tone: "orange",
        },
        {
            icon: ShoppingBag,
            label: "Active orders",
            value: formatNumber(
                overview.activeOrders
            ),
            description: "Currently in lifecycle",
            tone: "purple",
        },
        {
            icon: Navigation,
            label: "Out for delivery",
            value: formatNumber(
                dispatch.ordersOutForDelivery
            ),
            description: "Picked up by riders",
            tone: "blue",
        },
        {
            icon: Bike,
            label: "Online riders (live)",
            value: formatNumber(
                dispatch.onlineRiders
            ),
            description:
                dispatch.onlineRiders == null
                    ? "Live capacity unavailable"
                    : `${formatNumber(
                          dispatch.registeredRiders
                      )} registered`,
            tone: "green",
        },
        {
            icon: Clock3,
            label: "Awaiting dispatch",
            value: formatNumber(
                dispatch.waitingOrders
            ),
            description: "Ready without a rider",
            tone: "gold",
        },
        {
            icon: CircleCheck,
            label: "Delivered orders",
            value: formatNumber(
                overview.deliveredOrders
            ),
            description:
                totalCompleted > 0
                    ? `${formatPercentage(
                          overview.deliverySuccessRate
                      )} of terminal orders delivered`
                    : "No terminal orders yet",
            tone: "green",
        },
        {
            icon: AlertTriangle,
            label: "Delayed orders",
            value: formatNumber(
                delays.delayedOrders
            ),
            description: `${formatNumber(
                delays.monitoredOrders
            )} monitored orders`,
            tone: "red",
        },
        {
            icon: Layers3,
            label: "Available slots (live)",
            value: formatNumber(
                dispatch.availableDeliverySlots
            ),
            description:
                dispatch.availableDeliverySlots == null
                    ? "Capacity unavailable"
                    : "Free delivery capacity",
            tone: "blue",
        },
    ];

    return (
        <section className="operations-kpi-grid">
            {cards.map((card) => (
                <KpiCard
                    key={card.label}
                    {...card}
                />
            ))}
        </section>
    );
}

export function OrderLifecycleChart({ overview }) {
    const data = getOrderStatusData(overview);

    const hasOrders = data.some(
        (item) => item.value > 0
    );

    return (
        <section className="operations-panel">
            <div className="operations-panel-heading">
                <div>
                    <h2>Order lifecycle</h2>

                    <p>
                        Current status of selected-period orders
                    </p>
                </div>

                <Package size={21} />
            </div>

            {hasOrders ? (
                <div className="operations-chart">
                    <ResponsiveContainer
                        width="100%"
                        height="100%"
                    >
                        <BarChart
                            data={data}
                            margin={{
                                top: 12,
                                right: 12,
                                left: 0,
                                bottom: 5,
                            }}
                        >
                            <CartesianGrid
                                vertical={false}
                                strokeDasharray="4 4"
                                stroke="#e8ebe5"
                            />

                            <XAxis
                                dataKey="name"
                                axisLine={false}
                                tickLine={false}
                                tick={{
                                    fontSize: 10,
                                    fill: "#838a7e",
                                }}
                            />

                            <YAxis
                                allowDecimals={false}
                                axisLine={false}
                                tickLine={false}
                                width={45}
                                tick={{
                                    fontSize: 11,
                                    fill: "#838a7e",
                                }}
                            />

                            <Tooltip
                                cursor={{
                                    fill: "#f3f5ef",
                                }}
                                formatter={(value) => [
                                    formatNumber(value),
                                    "Orders",
                                ]}
                                contentStyle={{
                                    borderRadius: "12px",
                                    border: "1px solid #e5e8e1",
                                    fontSize: "12px",
                                }}
                            />

                            <Bar
                                dataKey="value"
                                radius={[7, 7, 0, 0]}
                                maxBarSize={45}
                                isAnimationActive={false}
                            >
                                {data.map((entry) => (
                                    <Cell
                                        key={entry.name}
                                        fill={entry.color}
                                    />
                                ))}
                            </Bar>
                        </BarChart>
                    </ResponsiveContainer>
                </div>
            ) : (
                <div className="operations-chart-empty">
                    <Package size={32} />
                    No order activity available yet.
                </div>
            )}

            <div className="operations-chart-legend">
                {data.map((item) => (
                    <div key={item.name}>
                        <span
                            className="operations-legend-dot"
                            style={{
                                background: item.color,
                            }}
                        />

                        <span>{item.name}</span>

                        <strong>
                            {formatNumber(item.value)}
                        </strong>
                    </div>
                ))}
            </div>
        </section>
    );
}

function MetricRow({ label, value }) {
    return (
        <div className="operations-metric-row">
            <span>{label}</span>
            <strong>{value}</strong>
        </div>
    );
}

export function DispatchMonitor({ dispatch }) {
    const rawUtilization =
        dispatch.riderUtilizationPercentage;

    const utilization =
        rawUtilization == null ||
        !Number.isFinite(Number(rawUtilization))
            ? null
            : Math.min(
                  100,
                  Math.max(
                      0,
                      Number(rawUtilization)
                  )
              );

    const pressure =
        dispatch.dispatchPressure || "UNKNOWN";

    return (
        <section className="operations-panel">
            <div className="operations-panel-heading">
                <div>
                    <h2>Dispatch monitor</h2>

                    <p>Selected-period order queues and live network capacity</p>
                </div>

                <Activity size={22} />
            </div>

            <div className="operations-pressure-row">
                <span>Dispatch pressure</span>

                <strong
                    className={`operations-pressure pressure-${pressure.toLowerCase()}`}
                >
                    {formatOperationsLabel(pressure)}
                </strong>
            </div>

            <div className="operations-utilization">
                <div className="operations-utilization-icon">
                    <Bike size={27} />
                </div>

                <strong>
                    {formatPercentage(utilization)}
                </strong>

                <span>Rider capacity utilization</span>

                {utilization !== null && (
                    <div
                        className="operations-progress-track"
                        role="progressbar"
                        aria-label="Rider capacity utilization"
                        aria-valuenow={utilization}
                        aria-valuemin={0}
                        aria-valuemax={100}
                    >
                        <div
                            className="operations-progress-fill"
                            style={{
                                width: `${utilization}%`,
                            }}
                        />
                    </div>
                )}
            </div>

            <div className="operations-metric-list">
                <MetricRow
                    label="Waiting for rider"
                    value={formatNumber(
                        dispatch.waitingOrders
                    )}
                />

                <MetricRow
                    label="Assigned, awaiting pickup"
                    value={formatNumber(
                        dispatch.assignedReadyOrders
                    )}
                />

                <MetricRow
                    label="Delayed assignments"
                    value={formatNumber(
                        dispatch.delayedAssignments
                    )}
                />

                <MetricRow
                    label="Oldest waiting order"
                    value={formatDuration(
                        dispatch.oldestWaitingSeconds
                    )}
                />

                <MetricRow
                    label="Average waiting time"
                    value={formatDuration(
                        dispatch.averageWaitingSeconds
                    )}
                />

                <MetricRow
                    label="Active rider assignments"
                    value={formatNumber(
                        dispatch.activeRiderAssignments
                    )}
                />

                <MetricRow
                    label="Riders carrying active orders"
                    value={formatNumber(
                        dispatch.ridersWithActiveOrders
                    )}
                />
            </div>

            <div className="operations-source-label">
                Capacity source:{" "}
                {formatOperationsLabel(
                    dispatch.capacityDataSource
                )}
            </div>
        </section>
    );
}

export function DelayReasonChart({ delays }) {
    const reasons = Array.isArray(delays.reasons)
        ? delays.reasons
        : [];

    const total = Number(delays.delayedOrders) || 0;

    return (
        <section className="operations-panel">
            <div className="operations-panel-heading">
                <div>
                    <h2>Delay classification</h2>

                    <p>
                        Current delays among selected-period orders
                    </p>
                </div>

                <AlertTriangle size={22} />
            </div>

            <div className="operations-delay-kpis">
                <div>
                    <strong>
                        {formatNumber(
                            delays.monitoredOrders
                        )}
                    </strong>

                    <span>Monitored orders</span>
                </div>

                <div>
                    <strong>
                        {formatNumber(
                            delays.delayedOrders
                        )}
                    </strong>

                    <span>Delayed orders</span>
                </div>

                <div>
                    <strong>
                        {delays.monitoredOrders > 0
                            ? formatPercentage(
                                  delays.delayPercentage
                              )
                            : "—"}
                    </strong>

                    <span>Delay rate</span>
                </div>
            </div>

            {reasons.length === 0 ? (
                <div className="operations-chart-empty">
                    <CircleCheck size={30} />

                    No delay reasons detected.
                </div>
            ) : (
                <div className="operations-delay-reasons">
                    {reasons.map((reason) => {
                        const percentage =
                            total > 0
                                ? Math.min(
                                      100,
                                      Math.max(
                                          0,
                                          (reason.orderCount /
                                              total) *
                                              100
                                      )
                                  )
                                : 0;

                        return (
                            <div
                                key={reason.reason}
                                className="operations-delay-reason"
                            >
                                <div>
                                    <span>
                                        {formatOperationsLabel(
                                            reason.reason
                                        )}
                                    </span>

                                    <strong>
                                        {formatNumber(
                                            reason.orderCount
                                        )}
                                    </strong>
                                </div>

                                <div className="operations-progress-track">
                                    <div
                                        className="operations-delay-fill"
                                        style={{
                                            width: `${percentage}%`,
                                        }}
                                    />
                                </div>
                            </div>
                        );
                    })}
                </div>
            )}

            <div className="operations-source-label">
                Source:{" "}
                {formatOperationsLabel(
                    delays.classificationSource
                )}
            </div>
        </section>
    );
}

export function PaymentAnalytics({ overview }) {
    return (
        <section className="operations-panel">
            <div className="operations-panel-heading">
                <div>
                    <h2>Payment analytics</h2>

                    <p>Payment state of selected-period virtual orders</p>
                </div>

                <Wallet size={22} />
            </div>

            <div className="operations-payment-grid">
                <div className="operations-payment-value operations-tone-green">
                    <CreditCard size={24} />

                    <strong>
                        {formatNumber(
                            overview.paidOrderValue
                        )}
                    </strong>

                    <span>Paid order value</span>
                </div>

                <div className="operations-payment-value operations-tone-blue">
                    <CircleCheck size={24} />

                    <strong>
                        {formatNumber(
                            overview.deliveredOrderValue
                        )}
                    </strong>

                    <span>Delivered order value</span>
                </div>

                <div className="operations-payment-value operations-tone-orange">
                    <RotateCcw size={24} />

                    <strong>
                        {formatNumber(
                            overview.refundedOrderValue
                        )}
                    </strong>

                    <span>Refunded order value</span>
                </div>
            </div>

            <div className="operations-metric-list">
                <MetricRow
                    label="Paid orders"
                    value={formatNumber(
                        overview.paidOrders
                    )}
                />

                <MetricRow
                    label="Refunded orders"
                    value={formatNumber(
                        overview.refundedOrders
                    )}
                />
            </div>

            <div className="operations-source-label">
                Virtual and mock payments only.
            </div>
        </section>
    );
}

export function PlatformActors({ overview }) {
    return (
        <div className="operations-actors-grid">
            <KpiCard
                icon={Users}
                label="New customers"
                value={formatNumber(
                    overview.totalCustomers
                )}
                description="Enabled customers registered in period"
                tone="purple"
            />

            <KpiCard
                icon={ChefHat}
                label="New restaurants"
                value={formatNumber(
                    overview.totalRestaurants
                )}
                description="Enabled restaurants registered in period"
                tone="orange"
            />

            <KpiCard
                icon={Bike}
                label="New riders"
                value={formatNumber(
                    overview.totalRiders
                )}
                description="Enabled riders registered in period"
                tone="green"
            />
        </div>
    );
}