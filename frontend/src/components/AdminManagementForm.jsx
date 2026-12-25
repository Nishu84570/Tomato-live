import {
    useEffect,
    useRef,
    useState,
} from "react";

import {
    X,
    Plus,
    Trash2,
    RotateCcw,
    LoaderCircle,
    AlertCircle,
    Check,
} from "lucide-react";

import { getApiError } from "../api/client";

import {
    createManagedItem,
    removeManagedItem,
    restoreManagedItem,
    updateManagedImage,
} from "../api/adminManagement";

import AdminImagePicker from "./AdminImagePicker";


const LABELS = {

    restaurants: "restaurant",

    riders: "rider",

    food: "food item",
};


// ==========================================
// INITIAL FORM DATA
// ==========================================

function initialForm(type) {

    const common = {

        name: "",

        image: null,
    };

    if (type === "restaurants") {

        return {

            ...common,

            password: "",

            lat: "28.9845",

            lng: "77.7064",

            preparationSeconds: "60",
        };
    }

    if (type === "riders") {

        return {

            ...common,

            password: "",

            lat: "28.9845",

            lng: "77.7064",

            speedKmh: "25",
        };
    }

    return {

        ...common,

        restaurantId: "",

        foodKey: "",

        description: "",

        category: "",

        price: "",

        preparationSeconds: "60",

        vegetarian: true,
    };
}


// ==========================================
// UNIQUE DISPLAY ID
// ==========================================

function shortId(id) {

    return String(id || "")
        .slice(0, 8)
        .toUpperCase();
}


function displayIdentity(item, items) {

    const prefix = shortId(item.id);

    const matches = items.filter(

        current =>
            shortId(current.id) === prefix
    );

    return matches.length > 1

        ? item.id

        : prefix;
}


// ==========================================
// REUSABLE DIALOG
// ==========================================

function ManagementDialog({

    title,

    children,

    busy,

    onClose,

}) {

    const ref = useRef(null);

    useEffect(() => {

        const dialog = ref.current;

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

            ref={ref}

            className="am-dialog"

            aria-label={title}

            onCancel={event => {

                event.preventDefault();

                if (!busy) {

                    onClose();
                }
            }}
        >

            <header className="am-dialog-header">

                <h2>{title}</h2>

                <button

                    type="button"

                    className="am-icon-button"

                    disabled={busy}

                    aria-label="Close dialog"

                    onClick={onClose}
                >

                    <X size={20} />

                </button>

            </header>

            {children}

        </dialog>
    );
}


// ==========================================
// REUSABLE FIELD
// ==========================================

function Field({

    label,

    children,

    full = false,

}) {

    return (

        <label

            className={

                `am-field ${full ? "am-field-full" : ""}`
            }
        >

            <span>{label}</span>

            {children}

        </label>
    );
}


// ==========================================
// ERROR MESSAGE
// ==========================================

function ErrorMessage({ error }) {

    if (!error) {

        return null;
    }

    return (

        <div

            className="am-error"

            role="alert"
        >

            <AlertCircle size={19} />

            <span>{error}</span>

        </div>
    );
}


// ==========================================
// CREATE RESTAURANT / RIDER / FOOD MODAL
// ==========================================

export function CreateManagementModal({

    type,

    restaurants = [],

    onClose,

    onComplete,

}) {

    const [form, setForm] =
        useState(() => initialForm(type));

    const [saving, setSaving] =
        useState(false);

    const [processing, setProcessing] =
        useState(false);

    const [error, setError] =
        useState("");

    const savingRef = useRef(false);


    const isFood =
        type === "food";

    const isRider =
        type === "riders";

    const isRestaurant =
        type === "restaurants";


    const availableRestaurants =
        restaurants.filter(item =>

            !item.admin_removed &&

            item.accepting_orders &&

            item.enabled
        );


    function change(name, value) {

        setForm(previous => ({

            ...previous,

            [name]: value,
        }));

        setError("");
    }


    // ======================================
    // BUILD REQUEST PAYLOAD
    // ======================================

    function buildPayload() {

        if (!form.name.trim()) {

            throw new Error(
                "Name is required."
            );
        }

        if (isFood) {

            if (
                !form.restaurantId ||

                !form.category.trim() ||

                !form.image
            ) {

                throw new Error(

                    "Restaurant, category and food image are required."
                );
            }

            const price =
                Number(form.price);

            const preparationSeconds =
                Number(form.preparationSeconds);


            if (
                !Number.isFinite(price) ||

                price <= 0 ||

                !Number.isInteger(preparationSeconds) ||

                preparationSeconds < 5 ||

                preparationSeconds > 7200
            ) {

                throw new Error(

                    "Enter a valid price and preparation duration."
                );
            }

            return {

                restaurantId:
                    form.restaurantId,

                foodKey:
                    form.foodKey.trim(),

                name:
                    form.name.trim(),

                description:
                    form.description.trim(),

                category:
                    form.category.trim(),

                price,

                preparationSeconds,

                vegetarian:
                    form.vegetarian,

                image:
                    form.image,
            };
        }


        if (
            form.password.length < 12 ||

            new TextEncoder()
                .encode(form.password)
                .length > 72
        ) {

            throw new Error(

                "Password must contain at least 12 characters and at most 72 UTF-8 bytes."
            );
        }


        const lat = Number(form.lat);

        const lng = Number(form.lng);


        if (
            !Number.isFinite(lat) ||

            !Number.isFinite(lng) ||

            lat < -90 ||

            lat > 90 ||

            lng < -180 ||

            lng > 180
        ) {

            throw new Error(
                "Invalid location coordinates."
            );
        }


        const payload = {

            name:
                form.name.trim(),

            password:
                form.password,

            lat,

            lng,

            image:
                form.image || null,
        };


        if (isRider) {

            const speed =
                Number(form.speedKmh);


            if (
                !Number.isFinite(speed) ||

                speed < 1 ||

                speed > 100
            ) {

                throw new Error(
                    "Enter a valid simulation speed."
                );
            }

            payload.speedKmh = speed;

        } else {

            const duration =
                Number(form.preparationSeconds);


            if (
                !Number.isInteger(duration) ||

                duration < 5 ||

                duration > 7200
            ) {

                throw new Error(
                    "Invalid preparation duration."
                );
            }

            payload.preparationSeconds =
                duration;
        }


        return payload;
    }


    // ======================================
    // CREATE ITEM
    // ======================================

    async function handleSubmit(event) {

        event.preventDefault();

        if (

            savingRef.current ||

            processing
        ) {

            return;
        }


        setError("");

        let payload;

        try {

            payload = buildPayload();

        } catch (exception) {

            setError(exception.message);

            return;
        }


        savingRef.current = true;

        setSaving(true);


        try {

            const result =
                await createManagedItem(

                    type,

                    payload
                );

            onComplete(result);

        } catch (exception) {

            setError(
                getApiError(exception)
            );

        } finally {

            savingRef.current = false;

            setSaving(false);
        }
    }


    return (

        <ManagementDialog

            title={`Add ${LABELS[type]}`}

            busy={saving}

            onClose={onClose}
        >

            <form

                className="am-form"

                onSubmit={handleSubmit}
            >

                <fieldset

                    className="am-form-grid"

                    disabled={saving}
                >

                    {/* RESTAURANT SELECTION */}

                    {isFood && (

                        <Field

                            label="Restaurant"

                            full
                        >

                            <select

                                required

                                value={form.restaurantId}

                                onChange={event =>
                                    change(

                                        "restaurantId",

                                        event.target.value
                                    )
                                }
                            >

                                <option value="">

                                    Select restaurant

                                </option>


                                {availableRestaurants.map(item => (

                                    <option

                                        key={item.id}

                                        value={item.id}
                                    >

                                        {item.name}

                                        {" "}({displayIdentity(
                                            item,
                                            availableRestaurants
                                        )})

                                    </option>
                                ))}

                            </select>

                        </Field>
                    )}


                    {/* NAME */}

                    <Field

                        label={

                            isRestaurant

                                ? "Restaurant name"

                                : isRider

                                    ? "Rider name"

                                    : "Food name"
                        }

                        full
                    >

                        <input

                            required

                            type="text"

                            maxLength={
                                isFood ? 150 : 100
                            }

                            value={form.name}

                            onChange={event =>
                                change(
                                    "name",
                                    event.target.value
                                )
                            }
                        />

                    </Field>


                    {/* ACCOUNT DETAILS */}

                    {!isFood && (

                        <>

                            <Field

                                label="Account password"

                                full
                            >

                                <input

                                    required

                                    type="password"

                                    minLength={12}

                                    maxLength={72}

                                    autoComplete="new-password"

                                    placeholder="Minimum 12 characters"

                                    value={form.password}

                                    onChange={event =>
                                        change(

                                            "password",

                                            event.target.value
                                        )
                                    }
                                />

                            </Field>


                            <Field label="Latitude">

                                <input

                                    required

                                    type="number"

                                    min="-90"

                                    max="90"

                                    step="any"

                                    value={form.lat}

                                    onChange={event =>
                                        change(
                                            "lat",
                                            event.target.value
                                        )
                                    }
                                />

                            </Field>


                            <Field label="Longitude">

                                <input

                                    required

                                    type="number"

                                    min="-180"

                                    max="180"

                                    step="any"

                                    value={form.lng}

                                    onChange={event =>
                                        change(
                                            "lng",
                                            event.target.value
                                        )
                                    }
                                />

                            </Field>

                            <p className="am-field-help am-field-full">

                                Default coordinates are in the demo city.

                            </p>

                        </>
                    )}


                    {/* RIDER SETTINGS */}

                    {isRider && (

                        <>

                            <Field label="Simulated speed (km/h)">

                                <input

                                    required

                                    type="number"

                                    min="1"

                                    max="100"

                                    step="0.1"

                                    value={form.speedKmh}

                                    onChange={event =>
                                        change(

                                            "speedKmh",

                                            event.target.value
                                        )
                                    }
                                />

                            </Field>


                            <Field label="Delivery capacity">

                                <input

                                    readOnly

                                    value="1 order"
                                />

                            </Field>

                            <div className="am-notice am-field-full">

                                Autonomous rider mode will be
                                configured automatically.

                            </div>

                        </>
                    )}


                    {/* PREPARATION SETTINGS */}

                    {(isRestaurant || isFood) && (

                        <Field

                            label="Preparation time (seconds)"

                            full={isRestaurant}
                        >

                            <input

                                required

                                type="number"

                                min="5"

                                max="7200"

                                step="1"

                                value={form.preparationSeconds}

                                onChange={event =>
                                    change(

                                        "preparationSeconds",

                                        event.target.value
                                    )
                                }
                            />

                        </Field>
                    )}


                    {isRestaurant && (

                        <div className="am-notice am-field-full">

                            Automatic kitchen workflow will
                            be enabled for this restaurant.

                        </div>
                    )}


                    {/* FOOD DETAILS */}

                    {isFood && (

                        <>

                            <Field label="Price (TC)">

                                <input

                                    required

                                    type="number"

                                    min="0.01"

                                    max="9999999999.99"

                                    step="0.01"

                                    value={form.price}

                                    onChange={event =>
                                        change(

                                            "price",

                                            event.target.value
                                        )
                                    }
                                />

                            </Field>


                            <Field label="Category">

                                <input

                                    required

                                    maxLength={80}

                                    placeholder="Pizza"

                                    value={form.category}

                                    onChange={event =>
                                        change(

                                            "category",

                                            event.target.value
                                        )
                                    }
                                />

                            </Field>


                            <Field label="Food type">

                                <select

                                    value={

                                        form.vegetarian

                                            ? "VEG"

                                            : "NON_VEG"
                                    }

                                    onChange={event =>
                                        change(

                                            "vegetarian",

                                            event.target.value === "VEG"
                                        )
                                    }
                                >

                                    <option value="VEG">

                                        Vegetarian

                                    </option>

                                    <option value="NON_VEG">

                                        Non-vegetarian

                                    </option>

                                </select>

                            </Field>


                            <Field

                                label="Food key (optional)"

                                full
                            >

                                <input

                                    maxLength={100}

                                    value={form.foodKey}

                                    placeholder="paneer-pizza"

                                    onChange={event =>
                                        change(

                                            "foodKey",

                                            event.target.value
                                        )
                                    }
                                />

                            </Field>


                            <p className="am-field-help am-field-full">

                                Use the same food key when the same
                                dish is available at multiple restaurants.

                            </p>


                            <Field

                                label="Description"

                                full
                            >

                                <textarea

                                    rows={3}

                                    maxLength={1000}

                                    value={form.description}

                                    onChange={event =>
                                        change(

                                            "description",

                                            event.target.value
                                        )
                                    }
                                />

                            </Field>

                        </>
                    )}


                    {/* IMAGE UPLOAD OR URL */}

                    <div className="am-field-full">

                        <AdminImagePicker

                            type={type}

                            value={form.image}

                            disabled={saving}

                            onChange={image =>
                                change("image", image)
                            }

                            onProcessingChange={
                                setProcessing
                            }
                        />


                        {!isFood && (

                            <p className="am-field-help">

                                Optional. A default role avatar will
                                be shown if no image is selected.

                            </p>
                        )}

                    </div>

                </fieldset>


                <ErrorMessage error={error} />


                <footer className="am-dialog-footer">

                    <button

                        type="button"

                        className="am-secondary-button"

                        disabled={saving}

                        onClick={onClose}
                    >

                        Cancel

                    </button>


                    <button

                        type="submit"

                        className="am-primary-button"

                        disabled={

                            saving ||

                            processing ||

                            (isFood && !form.image)
                        }
                    >

                        {saving ? (

                            <LoaderCircle

                                size={18}

                                className="am-spin"
                            />

                        ) : (

                            <Plus size={18} />

                        )}

                        {saving

                            ? "Saving..."

                            : `Add ${LABELS[type]}`}

                    </button>

                </footer>

            </form>

        </ManagementDialog>
    );
}


// ==========================================
// UPDATE EXISTING IMAGE MODAL
// ==========================================

export function EditManagementImageModal({

    type,

    item,

    image,

    onClose,

    onComplete,

}) {

    const [value, setValue] =
        useState(image || null);

    const [processing, setProcessing] =
        useState(false);

    const [saving, setSaving] =
        useState(false);

    const [error, setError] =
        useState("");

    const savingRef = useRef(false);


    async function saveImage(event) {

        event.preventDefault();

        if (
            processing ||

            savingRef.current
        ) {

            return;
        }


        savingRef.current = true;

        setSaving(true);

        setError("");


        try {

            await updateManagedImage(

                type,

                item.id,

                value
            );


            onComplete(

                item.id,

                value
            );

        } catch (exception) {

            setError(
                getApiError(exception)
            );

        } finally {

            savingRef.current = false;

            setSaving(false);
        }
    }


    return (

        <ManagementDialog

            title="Change image"

            busy={saving}

            onClose={onClose}
        >

            <form

                className="am-form"

                onSubmit={saveImage}
            >

                <div className="am-notice">

                    {item.name}

                    {" "}

                    (#{shortId(item.id)})

                </div>


                <div style={{ margin: "18px 0" }}>

                    <AdminImagePicker

                        type={type}

                        value={value}

                        disabled={saving}

                        onChange={setValue}

                        onProcessingChange={
                            setProcessing
                        }
                    />

                </div>


                <ErrorMessage error={error} />


                <footer className="am-dialog-footer">

                    <button

                        type="button"

                        className="am-secondary-button"

                        disabled={saving}

                        onClick={onClose}
                    >

                        Cancel

                    </button>


                    <button

                        type="submit"

                        className="am-primary-button"

                        disabled={
                            saving || processing
                        }
                    >

                        {saving ? (

                            <LoaderCircle

                                size={18}

                                className="am-spin"
                            />

                        ) : (

                            <Check size={18} />

                        )}

                        {saving

                            ? "Saving..."

                            : "Save image"}

                    </button>

                </footer>

            </form>

        </ManagementDialog>
    );
}


// ==========================================
// REMOVE / RESTORE MODAL
// ==========================================

export function ConfirmManagementModal({

    type,

    item,

    restoring,

    onClose,

    onComplete,

}) {

    const [busy, setBusy] =
        useState(false);

    const [error, setError] =
        useState("");

    const busyRef =
        useRef(false);


    async function confirmAction() {

        if (busyRef.current) {

            return;
        }

        busyRef.current = true;

        setBusy(true);

        setError("");


        try {

            if (restoring) {

                await restoreManagedItem(

                    type,

                    item.id
                );

            } else {

                await removeManagedItem(

                    type,

                    item.id
                );
            }


            onComplete();

        } catch (exception) {

            setError(
                getApiError(exception)
            );

        } finally {

            busyRef.current = false;

            setBusy(false);
        }
    }


    return (

        <ManagementDialog

            title={

                restoring

                    ? "Restore confirmation"

                    : "Remove confirmation"
            }

            busy={busy}

            onClose={onClose}
        >

            <div className="am-confirm-content">

                <div

                    className={

                        restoring

                            ? "am-confirm-icon am-confirm-restore"

                            : "am-confirm-icon"
                    }
                >

                    {restoring

                        ? <RotateCcw size={31} />

                        : <Trash2 size={31} />}

                </div>


                <h3>

                    {item.name}

                    {" "}

                    (#{shortId(item.id)})

                </h3>


                <p>

                    {restoring

                        ? "Restore this item to the available pool?"

                        : "Remove this item from the available pool?"}

                </p>


                {!restoring && (

                    <small>

                        Existing orders and history
                        will be preserved.

                    </small>
                )}

            </div>


            <ErrorMessage error={error} />


            <footer className="am-dialog-footer">

                <button

                    type="button"

                    className="am-secondary-button"

                    disabled={busy}

                    onClick={onClose}
                >

                    Cancel

                </button>


                <button

                    type="button"

                    className={

                        restoring

                            ? "am-primary-button"

                            : "am-danger-button"
                    }

                    disabled={busy}

                    onClick={confirmAction}
                >

                    {busy && (

                        <LoaderCircle

                            size={18}

                            className="am-spin"
                        />
                    )}


                    {busy

                        ? "Processing..."

                        : restoring

                            ? "Restore"

                            : "Confirm removal"}

                </button>

            </footer>

        </ManagementDialog>
    );
}