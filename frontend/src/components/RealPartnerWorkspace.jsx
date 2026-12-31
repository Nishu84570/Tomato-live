import { useEffect, useRef, useState } from "react";
import { Store, RefreshCw, ClipboardList, Plus, CookingPot } from "lucide-react";
import api from "../api/client";
import "../styles/components/RealPartnerWorkspace.css";

const SIZE = 20;
const ROOT = "/real/partner";
const ADMIN = "/admin/real-partners/applications";

const LABELS = {
    PENDING: "Awaiting admin approval",
    APPROVED: "Approved",
    REJECTED: "Rejected",
    PLACED: "New order",
    ACCEPTED: "Accepted",
    PREPARING: "Preparing",
    READY_FOR_PICKUP: "Ready for pickup",
    REJECTION_REQUESTED: "Refund review required"
};

const money = value => new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR"
}).format(Number(value) / 100);

function message(error) {
    switch (error?.response?.status) {
        case 400:
            return "Check the submitted values and try again.";
        case 401:
        case 403:
            return "Your account does not have permission for this action.";
        case 404:
        case 503:
            return "Partner service is unavailable. Refresh and try again.";
        case 409:
            return "The state has changed or a requirement is missing. Refresh before retrying.";
        case 429:
            return "Too many requests. Please wait before retrying.";
        default:
            return "Request failed. Please try again.";
    }
}

function useList(path, revision) {
    const [state, setState] = useState({
        path: null, revision: null, items: [], error: ""
    });

    useEffect(() => {
        if (!path) return;

        const controller = new AbortController();

        api.get(path, { signal: controller.signal })
            .then(({ data }) => {
                if (!Array.isArray(data)) {
                    throw new Error("Unexpected list response");
                }

                if (!controller.signal.aborted) {
                    setState({ path, revision, items: data, error: "" });
                }
            })
            .catch(err => {
                if (!controller.signal.aborted) {
                    setState({
                        path, revision, items: [], error: message(err)
                    });
                }
            });

        return () => controller.abort();
    }, [path, revision]);

    return {
        items: state.path === path ? state.items : [],
        error: state.path === path && state.revision === revision
            ? state.error : "",
        loading: Boolean(path) &&
            (state.path !== path || state.revision !== revision)
    };
}

function useTask() {
    const lock = useRef(false);
    const mounted = useRef(true);
    const [busy, setBusy] = useState(false);
    const [feedback, setFeedback] = useState(null);

    useEffect(() => {
        mounted.current = true;
        return () => { mounted.current = false; };
    }, []);

    async function run(work, success) {
        if (lock.current) return false;

        lock.current = true;
        setBusy(true);
        setFeedback(null);

        try {
            await work();

            if (mounted.current) {
                setFeedback({ text: success, error: false });
            }

            return true;
        } catch (err) {
            if (mounted.current) {
                setFeedback({ text: message(err), error: true });
            }
            return false;
        } finally {
            lock.current = false;
            if (mounted.current) setBusy(false);
        }
    }

    return { busy, feedback, run };
}

function Feedback({ value }) {
    return value && (
        <p className="tp-feedback" data-error={value.error}
            role={value.error ? "alert" : "status"}>
            {value.text}
        </p>
    );
}

function ListState({ list, empty }) {
    if (list.error) {
        return <p role="alert" className="tp-feedback"
            data-error="true">{list.error}</p>;
    }

    if (list.loading) {
        return <p className="tp-muted" role="status">Loading...</p>;
    }

    if (!list.items.length && empty) {
        return <p className="tp-muted">{empty}</p>;
    }

    return null;
}

function Badge({ state }) {
    return <span className="tp-badge" data-state={state}>
        {LABELS[state] || state}
    </span>;
}

function Pager({ page, setPage, list, busy }) {
    return <div className="tp-pager">
        <button type="button" className="tp-btn"
            disabled={busy || list.loading || page === 0}
            onClick={() => setPage(p => p - 1)}>
            Previous
        </button>
        <span>Page {page + 1}</span>
        <button type="button" className="tp-btn"
            disabled={busy || list.loading ||
                list.items.length < SIZE || page * SIZE >= 10000}
            onClick={() => setPage(p => p + 1)}>
            Next
        </button>
    </div>;
}

function toPaise(text) {
    if (!/^\d{1,5}(?:\.\d{1,2})?$/.test(text)) return null;

    const [whole, fraction = ""] = text.split(".");
    const result = Number(whole) * 100 +
        Number(fraction.padEnd(2, "0"));

    return result >= 100 && result <= 1000000 ? result : null;
}

function OrderCard({ order, busy, onAction }) {
    const action = {
        PLACED: ["ACCEPT", "Accept order"],
        ACCEPTED: ["START_PREPARATION", "Start preparation"],
        PREPARING: ["READY", "Ready for pickup"]
    }[order.fulfillmentStatus];

    return <article className="tp-order">
        <header className="tp-row">
            <strong>Order #{order.id.slice(0, 8).toUpperCase()}</strong>
            <Badge state={order.fulfillmentStatus}/>
        </header>

        <p className="tp-muted">
            {new Date(order.placedAt).toLocaleString("en-IN")}
        </p>

        <ul className="tp-items">
            {order.items.map((item, i) =>
                <li key={i}>
                    <span>{item.quantity} x {item.name}</span>
                    <strong>{money(item.quantity * item.unitPricePaise)}</strong>
                </li>
            )}
        </ul>

        <div className="tp-row tp-total">
            <span>Order total</span>
            <strong>{money(order.totalPaise)}</strong>
        </div>

        {action && (
            <button type="button" className="tp-btn tp-primary"
                disabled={busy}
                onClick={() => onAction(order.id, action[0], null)}>
                {action[1]}
            </button>
        )}

        {order.fulfillmentStatus === "PLACED" && (
            <form className="tp-form tp-reject" onSubmit={e => {
                e.preventDefault();

                const reason = String(
                    new FormData(e.currentTarget).get("reason") || ""
                ).trim();

                if (reason.length >= 3) {
                    onAction(order.id, "REJECT", reason);
                }
            }}>
                <label>Reason for rejection
                    <input name="reason" required minLength={3}
                        maxLength={300}
                        pattern=".*[^ ].*[^ ].*[^ ].*"
                        placeholder="Item unavailable" disabled={busy}/>
                </label>

                <button className="tp-btn tp-danger" disabled={busy}>
                    Reject - request refund review
                </button>
            </form>
        )}

        {order.fulfillmentStatus === "REJECTION_REQUESTED" && (
            <p className="tp-muted">
                Refund has not been processed.
            </p>
        )}
    </article>;
}

function RestaurantPanel({ restaurant, revision, refreshing, onRefresh }) {
    const [local, setLocal] = useState(0);
    const [menuPage, setMenuPage] = useState(0);
    const [orderPage, setOrderPage] = useState(0);
    const [priceError, setPriceError] = useState("");
    const task = useTask();

    const endpoint = ROOT + "/restaurants/" + restaurant.id;
    const version = revision + ":" + local;

    const menu = useList(
        endpoint + "/menu?limit=" + SIZE +
        "&offset=" + menuPage * SIZE, version
    );

    const orders = useList(
        endpoint + "/orders?limit=" + SIZE +
        "&offset=" + orderPage * SIZE, version
    );

    const reload = () => setLocal(n => n + 1);

    async function addMenu(event) {
        event.preventDefault();

        const form = event.currentTarget;
        const data = new FormData(form);
        const pricePaise = toPaise(
            String(data.get("price") || "").trim()
        );

        if (pricePaise === null) {
            setPriceError("Enter a price from Rs. 1 to Rs. 10,000 with up to two decimal places.");
            return;
        }

        setPriceError("");

        const ok = await task.run(() => api.post(endpoint + "/menu", {
            name: String(data.get("name")).trim(),
            description: String(data.get("description") || "").trim(),
            pricePaise
        }), "Menu item saved.");

        if (ok) {
            form.reset();
            setMenuPage(0);
            reload();
        }
    }

    async function publish() {
        const ok = await task.run(() => api.post(endpoint + "/publish", {
            active: !restaurant.active
        }), restaurant.active
            ? "Restaurant unpublished."
            : "Restaurant published in the test catalog.");

        if (ok) onRefresh();
    }

    async function changeOrder(id, action, reason) {
        const ok = await task.run(() =>
            api.post(endpoint + "/orders/" + id + "/action", {
                action, reason
            }),
            action === "REJECT"
                ? "Rejection recorded. Refund review is pending."
                : "Order status updated."
        );

        if (ok) reload();
    }

    return <>
        <section className="tp-panel tp-row">
            <div>
                <h2>{restaurant.name}</h2>
                <p className="tp-muted">
                    {restaurant.city} | {restaurant.memberRole}
                </p>
            </div>

            <div className="tp-actions">
                <span className="tp-badge"
                    data-state={restaurant.active ? "APPROVED" : "PENDING"}>
                    {restaurant.active ? "Published" : "Unpublished"}
                </span>

                {restaurant.memberRole === "OWNER" && (
                    <button className="tp-btn tp-primary"
                        disabled={task.busy || refreshing}
                        onClick={publish}>
                        {restaurant.active ? "Unpublish" : "Publish restaurant"}
                    </button>
                )}

                <button type="button" className="tp-btn"
                    disabled={task.busy} onClick={reload}>
                    <RefreshCw size={16}/> Refresh
                </button>
            </div>
        </section>

        <Feedback value={task.feedback}/>

        <div className="tp-grid">
            <section className="tp-panel">
                <h2><CookingPot size={21}/> Menu</h2>

                <form className="tp-form" onSubmit={addMenu}>
                    <label>Item name
                        <input name="name" required minLength={2}
                            maxLength={150} disabled={task.busy}/>
                    </label>

                    <label>Description
                        <input name="description" maxLength={500}
                            disabled={task.busy}/>
                    </label>

                    <label>Price (INR)
                        <input name="price" inputMode="decimal"
                            required maxLength={8} placeholder="149.00"
                            disabled={task.busy}/>
                    </label>

                    {priceError && (
                        <p role="alert" className="tp-feedback"
                            data-error="true">{priceError}</p>
                    )}

                    <button className="tp-btn tp-primary" disabled={task.busy}>
                        <Plus size={17}/> Add menu item
                    </button>
                </form>

                <ListState list={menu}
                    empty="No menu items. Add the first item before publishing."/>

                <div className="tp-list">
                    {menu.items.map(item =>
                        <article key={item.id} className="tp-list-row">
                            <div>
                                <strong>{item.name}</strong>
                                <p className="tp-muted">
                                    {item.description ||
                                        (item.available ? "Available" : "Unavailable")}
                                </p>
                            </div>
                            <strong>{money(item.pricePaise)}</strong>
                        </article>
                    )}
                </div>

                <Pager page={menuPage} setPage={setMenuPage}
                    list={menu} busy={task.busy}/>
            </section>

            <section className="tp-panel">
                <h2><ClipboardList size={21}/> Paid orders</h2>

                <ListState list={orders} empty="No verified test orders yet."/>

                <div className="tp-list">
                    {orders.items.map(order =>
                        <OrderCard key={order.id} order={order}
                            busy={task.busy || orders.loading}
                            onAction={changeOrder}/>
                    )}
                </div>

                <Pager page={orderPage} setPage={setOrderPage}
                    list={orders} busy={task.busy}/>
            </section>
        </div>
    </>;
}

export default function RealPartnerWorkspace({ refreshKey = 0 }) {
    const [revision, setRevision] = useState(0);
    const [selected, setSelected] = useState(null);

    const version = refreshKey + ":" + revision;

    const applications = useList(ROOT + "/applications", version);
    const restaurants = useList(ROOT + "/restaurants", version);
    const task = useTask();

    const restaurant = restaurants.items.find(r => r.id === selected)
        || restaurants.items[0];

    const active = applications.items.find(
        a => ["PENDING", "APPROVED"].includes(a.status)
    );

    const canApply = !applications.loading && !applications.error &&
        !restaurants.loading && !restaurants.error &&
        !active && !restaurant;

    const refresh = () => setRevision(n => n + 1);

    async function apply(event) {
        event.preventDefault();

        const form = event.currentTarget;
        const fields = new FormData(form);

        const ok = await task.run(() =>
            api.post(ROOT + "/applications", {
                name: String(fields.get("name")).trim(),
                city: String(fields.get("city")).trim(),
                description: String(fields.get("description") || "").trim()
            }),
            "Application submitted for sandbox review."
        );

        if (ok) {
            form.reset();
            refresh();
        }
    }

    return <section className="tp-workspace">
        <div className="tp-intro tp-row">
            <div>
                <h2><Store size={24}/> Restaurant partner</h2>
                <p className="tp-muted">
                    Sandbox onboarding, menu and order management.
                    No real food sales or settlements.
                </p>
            </div>

            <button type="button" className="tp-btn"
                onClick={refresh} disabled={task.busy}>
                <RefreshCw size={16}/> Refresh workspace
            </button>
        </div>

        <Feedback value={task.feedback}/>

        {canApply && (
            <section className="tp-panel">
                <h2>Apply as a restaurant partner</h2>

                <form className="tp-form" onSubmit={apply}>
                    <label>Restaurant name
                        <input name="name" required minLength={2}
                            maxLength={150} disabled={task.busy}/>
                    </label>

                    <label>City
                        <input name="city" required minLength={2}
                            maxLength={100} disabled={task.busy}/>
                    </label>

                    <label>Description
                        <input name="description" maxLength={500}
                            disabled={task.busy}/>
                    </label>

                    <button className="tp-btn tp-primary" disabled={task.busy}>
                        Submit application
                    </button>
                </form>
            </section>
        )}

        <section className="tp-panel">
            <h2>Partner application</h2>

            <ListState list={applications} empty="No application submitted."/>

            {applications.items.slice(0, 5).map(a =>
                <article className="tp-list-row" key={a.id}>
                    <div>
                        <strong>{a.name}</strong>
                        <p className="tp-muted">{a.city}</p>
                        {a.reviewReason && <p>{a.reviewReason}</p>}
                    </div>
                    <Badge state={a.status}/>
                </article>
            )}
        </section>

        <ListState list={restaurants}
            empty={active?.status === "APPROVED"
                ? "No active restaurant membership." : ""}/>

        {restaurants.items.length > 1 && (
            <label className="tp-select">Choose restaurant
                <select value={restaurant.id}
                    onChange={e => setSelected(e.target.value)}>
                    {restaurants.items.map(r =>
                        <option value={r.id} key={r.id}>{r.name}</option>
                    )}
                </select>
            </label>
        )}

        {restaurant && (
            <RestaurantPanel key={restaurant.id}
                restaurant={restaurant}
                revision={version}
                refreshing={restaurants.loading}
                onRefresh={refresh}/>
        )}
    </section>;
}

export function RealPartnerAdmin() {
    const [status, setStatus] = useState("PENDING");
    const [page, setPage] = useState(0);
    const [revision, setRevision] = useState(0);
    const task = useTask();

    const queue = useList(
        ADMIN + "?status=" + status +
        "&limit=" + SIZE + "&offset=" + page * SIZE,
        revision
    );

    const refresh = () => setRevision(n => n + 1);

    async function review(id, decision, reason) {
        const ok = await task.run(() =>
            api.post(ADMIN + "/" + id + "/review", {
                decision, reason
            }),
            decision === "APPROVE"
                ? "Sandbox partner approved."
                : "Application rejected."
        );

        if (ok) refresh();
    }

    return <section className="tp-workspace tp-admin">
        <div className="tp-intro tp-row">
            <div>
                <h2><Store size={24}/> Restaurant partner approvals</h2>
                <p className="tp-muted">
                    Approve test catalog access only.
                    Live merchant verification is not included.
                </p>
            </div>

            <button type="button" className="tp-btn"
                disabled={task.busy} onClick={refresh}>
                <RefreshCw size={16}/> Refresh
            </button>
        </div>

        <Feedback value={task.feedback}/>

        <section className="tp-panel">
            <div className="tp-actions">
                {["PENDING", "APPROVED", "REJECTED"].map(s =>
                    <button type="button" key={s}
                        className={"tp-btn" + (status === s ? " tp-primary" : "")}
                        aria-pressed={status === s}
                        disabled={task.busy}
                        onClick={() => {
                            setStatus(s);
                            setPage(0);
                        }}>
                        {s.charAt(0) + s.slice(1).toLowerCase()}
                    </button>
                )}
            </div>

            <ListState list={queue} empty="No applications in this queue."/>

            <div className="tp-list">
                {queue.items.map(a =>
                    <article className="tp-order" key={a.id}>
                        <header className="tp-row">
                            <strong>{a.name}</strong>
                            <Badge state={a.status}/>
                        </header>

                        <p className="tp-muted">
                            {a.city} | Submitted {
                                new Date(a.createdAt).toLocaleString("en-IN")
                            }
                        </p>

                        <p>{a.description}</p>

                        {a.reviewReason && <p>{a.reviewReason}</p>}

                        {a.status === "PENDING" && <>
                            <button type="button" className="tp-btn tp-primary"
                                disabled={task.busy || queue.loading}
                                onClick={() => review(
                                    a.id, "APPROVE", "Sandbox partner approved"
                                )}>
                                Approve sandbox partner
                            </button>

                            <form className="tp-form tp-reject" onSubmit={e => {
                                e.preventDefault();

                                const reason = String(
                                    new FormData(e.currentTarget).get("reason") || ""
                                ).trim();

                                if (reason.length >= 3) {
                                    review(a.id, "REJECT", reason);
                                }
                            }}>
                                <label>Rejection reason
                                    <input name="reason" required
                                        minLength={3} maxLength={300}
                                        pattern=".*[^ ].*[^ ].*[^ ].*"
                                        disabled={task.busy || queue.loading}/>
                                </label>

                                <button className="tp-btn tp-danger"
                                    disabled={task.busy || queue.loading}>
                                    Reject application
                                </button>
                            </form>
                        </>}
                    </article>
                )}
            </div>

            <Pager page={page} setPage={setPage}
                list={queue} busy={task.busy}/>
        </section>
    </section>;
}