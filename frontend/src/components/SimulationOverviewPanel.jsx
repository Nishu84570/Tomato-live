import { Component, lazy, Suspense } from "react";
import { Activity, ChefHat, Bike, RefreshCw } from "lucide-react";
import "../styles/components/SimulationOverviewPanel.css";


const LazySimulationScene = lazy(() => import("./SimulationScene3D"));

class SceneBoundary extends Component {
    state = { failed: false };

    static getDerivedStateFromError() {
        return { failed: true };
    }

    render() {
        if (this.state.failed) {
            return (
                <div className="sim-scene-fallback">
                    3D scene unavailable. Live counters remain active.
                </div>
            );
        }
        return this.props.children;
    }
}
export default function SimulationOverviewPanel({ overview, mode, onRefresh, refreshing }) {
    if (!overview) return null;

    const kitchen = mode === "restaurant";

    const metrics = kitchen
        ? [
            ["Incoming", overview.incoming, "amber"],
            ["Preparing", overview.preparing, "blue"],
            ["Ready", overview.ready, "green"],
            ["Collected - 15 min", overview.recentlyCollected, "purple"],
        ]
        : [
            ["Idle riders", overview.idleRiders, "purple"],
            ["Pending offers", overview.pendingOffers, "amber"],
            ["Assigned", overview.assigned, "blue"],
            ["Delivering", overview.delivering, "green"],
            ["Delivered - 15 min", overview.recentlyDelivered, "blue"],
        ];

    const SceneIcon = kitchen ? ChefHat : Bike;

    return (
        <section className="sim-overview">
            <div className="sim-overview-heading">
                <div className="sim-overview-title">
                    <span className="sim-overview-icon">
                        <SceneIcon size={23} />
                    </span>
                    <div>
                        <h2>
                            {kitchen
                                ? "Live kitchen network"
                                : "Live delivery network"}
                        </h2>

                    </div>
                </div>

                <span className="sim-live-badge">
                    <Activity size={15} />
                    Simulation activity
                </span>

                {!kitchen && onRefresh && (
                    <button
                        type="button"
                        className="actor-refresh-button sim-network-refresh"
                        onClick={onRefresh}
                        disabled={refreshing}
                    >
                        <RefreshCw
                            size={16}
                            className={refreshing ? "actor-spin" : ""}
                        />
                        Refresh
                    </button>
                )}
            </div>

            <div className="sim-overview-grid">
                {metrics.map(([label, value, color]) => (
                    <div className={`sim-metric sim-${color}`} key={label}>
                        <span>{label}</span>
                        <strong>{value ?? 0}</strong>
                    </div>
                ))}
            </div>
                    {kitchen && (<SceneBoundary>
                <Suspense fallback={
                    <div className="sim-scene-fallback">
                        Loading 3D simulation...
                    </div>
                }>
                    <LazySimulationScene overview={overview} mode={mode} />
                </Suspense>
            </SceneBoundary>)}
        </section>
    );
}
