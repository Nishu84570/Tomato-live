import {
    useEffect,
    useId,
    useRef,
    useState,
} from "react";

import {
    ChefHat,
    Bike,
    Utensils,
    ImagePlus,
    Upload,
    Link2,
    Trash2,
    LoaderCircle,
    AlertCircle,
    CheckCircle2,
    ShieldCheck,
} from "lucide-react";

import {
    normalizeAdminImageUrl,
} from "../utils/adminImageUrl";

import "../styles/components/AdminImagePicker.css";
import "../styles/components/AdminImagePickerEnhancements.css";


// ==========================================
// CONFIGURATION
// ==========================================

const MAX_FILE_SIZE = 5 * 1024 * 1024;

const MAX_SAVED_IMAGE_LENGTH = 180000;

const MAX_COMPRESSED_LENGTH = 130000;

const IMAGE_TIMEOUT = 12000;

const SUPPORTED_TYPES = [
    "image/jpeg",
    "image/png",
    "image/webp",
];


// ==========================================
// IMAGE VALIDATION
// ==========================================

export function isAllowedImage(value) {

    if (
        typeof value !== "string" ||
        !value.trim()
    ) {
        return false;
    }

    const input = value.trim();

    if (
        input.startsWith(
            "data:image/jpeg;base64,"
        )
    ) {
        return (
            input.length <= MAX_SAVED_IMAGE_LENGTH &&
            /^data:image\/jpeg;base64,[A-Za-z0-9+/]+={0,2}$/.test(
                input
            )
        );
    }

    try {
        const url = new URL(input);

        const hostname = url.hostname
            .toLowerCase()
            .replace(/\.$/, "");

        return (
            url.protocol === "https:" &&
            !url.username &&
            !url.password &&
            hostname.includes(".") &&
            !hostname.endsWith(".local") &&
            !hostname.endsWith(".internal") &&
            !hostname.endsWith(".localhost") &&
            !hostname.endsWith(".test") &&
            !/^[0-9.]+$/.test(hostname) &&
            (!url.port || url.port === "443") &&
            input.length <= 2048
        );

    } catch {
        return false;
    }
}


// ==========================================
// DEFAULT AVATARS
// ==========================================

const DEFAULT_ICONS = {
    restaurants: ChefHat,
    riders: Bike,
    food: Utensils,
};


// ==========================================
// MANAGEMENT AVATAR
// ==========================================

export function ManagementAvatar({
    type,
    image,
    name,
    large = false,
}) {

    const [failedImage, setFailedImage] =
        useState(null);

    const Icon =
        DEFAULT_ICONS[type] || ImagePlus;

    const showImage =
        image &&
        isAllowedImage(image) &&
        failedImage !== image;

    return (

        <div
            className={
                `amp-avatar amp-avatar-${type}` +
                (large ? " amp-avatar-large" : "")
            }
        >

            {showImage ? (

                <img
                    src={image}
                    alt={`${name || "Management item"} image`}
                    loading={large ? "eager" : "lazy"}
                    referrerPolicy="no-referrer"
                    decoding="async"
                    onError={() =>
                        setFailedImage(image)
                    }
                />

            ) : (

                <div className="amp-default-avatar">

                    <Icon
                        size={large ? 46 : 30}
                        strokeWidth={1.6}
                    />

                </div>

            )}

        </div>

    );
}


// ==========================================
// LOAD AND VERIFY IMAGE
// ==========================================

function loadImage(source) {

    return new Promise((resolve, reject) => {

        const image = new Image();

        image.referrerPolicy = "no-referrer";

        let finished = false;

        let timer;

        function cleanup() {

            clearTimeout(timer);

            image.onload = null;
            image.onerror = null;
        }

        function fail(message) {

            if (finished) {
                return;
            }

            finished = true;

            cleanup();

            image.removeAttribute("src");

            reject(new Error(message));
        }

        timer = setTimeout(() => {

            fail(
                "Image loading timed out. Try another URL."
            );

        }, IMAGE_TIMEOUT);

        image.onload = () => {

            if (finished) {
                return;
            }

            if (
                !image.naturalWidth ||
                !image.naturalHeight
            ) {

                fail("Invalid image dimensions.");

                return;
            }

            finished = true;

            cleanup();

            resolve(image);
        };

        image.onerror = () => {

            fail(
                "Image could not be loaded. The URL may be broken or access may be blocked."
            );
        };

        image.src = source;
    });
}


// ==========================================
// IMAGE COMPRESSION
// ==========================================

async function compressImage(file) {

    if (
        !SUPPORTED_TYPES.includes(file.type)
    ) {
        throw new Error(
            "Choose a JPG, PNG or WebP image."
        );
    }

    if (file.size > MAX_FILE_SIZE) {
        throw new Error(
            "Image must be smaller than 5 MB."
        );
    }

    const objectUrl =
        URL.createObjectURL(file);

    try {

        const image =
            await loadImage(objectUrl);

        if (
            image.naturalWidth *
            image.naturalHeight >
            40000000
        ) {
            throw new Error(
                "Image resolution is too large."
            );
        }

        const canvas =
            document.createElement("canvas");

        canvas.width = 480;
        canvas.height = 320;

        const context =
            canvas.getContext("2d");

        if (!context) {
            throw new Error(
                "Image processing unavailable."
            );
        }

        const scale = Math.max(

            canvas.width /
                image.naturalWidth,

            canvas.height /
                image.naturalHeight
        );

        const width =
            image.naturalWidth * scale;

        const height =
            image.naturalHeight * scale;

        context.fillStyle = "#ffffff";

        context.fillRect(
            0,
            0,
            canvas.width,
            canvas.height
        );

        context.drawImage(
            image,
            (canvas.width - width) / 2,
            (canvas.height - height) / 2,
            width,
            height
        );

        for (
            const quality of [
                0.85,
                0.7,
                0.55,
                0.4,
                0.3,
            ]
        ) {

            const result =
                canvas.toDataURL(
                    "image/jpeg",
                    quality
                );

            if (
                result.length <=
                    MAX_COMPRESSED_LENGTH &&
                isAllowedImage(result)
            ) {
                return result;
            }
        }

        throw new Error(
            "Unable to compress this image."
        );

    } finally {

        URL.revokeObjectURL(objectUrl);
    }
}


// ==========================================
// BASE64 IMAGE CONVERSION
// ==========================================

async function convertBase64Image(value) {

    const match = value.match(
        /^data:(image\/(?:jpeg|png|webp));base64,([A-Za-z0-9+/\s=]+)$/i
    );

    if (!match) {
        throw new Error(
            "Unsupported Base64 image format. Use JPG, PNG or WebP."
        );
    }

    const mimeType =
        match[1].toLowerCase();

    const encoded =
        match[2].replace(/\s/g, "");

    if (
        encoded.length >
        Math.ceil(MAX_FILE_SIZE / 3) * 4
    ) {
        throw new Error(
            "Base64 image must be smaller than 5 MB."
        );
    }

    let decoded;

    try {
        decoded = atob(encoded);
    } catch {
        throw new Error(
            "Invalid Base64 image."
        );
    }

    if (decoded.length > MAX_FILE_SIZE) {
        throw new Error(
            "Image must be smaller than 5 MB."
        );
    }

    const bytes =
        new Uint8Array(decoded.length);

    for (
        let index = 0;
        index < decoded.length;
        index++
    ) {
        bytes[index] =
            decoded.charCodeAt(index);
    }

    const imageFile = new Blob(
        [bytes],
        { type: mimeType }
    );

    return compressImage(imageFile);
}


// ==========================================
// MAIN IMAGE PICKER
// ==========================================

export default function AdminImagePicker({
    type,
    value,
    onChange,
    onProcessingChange,
    disabled = false,
}) {

    const fieldId = useId();

    const [method, setMethod] = useState(
        value?.startsWith("https://")
            ? "url"
            : "upload"
    );

    const [url, setUrl] = useState(
        value?.startsWith("https://")
            ? value
            : ""
    );

    const [status, setStatus] =
        useState("idle");

    const [error, setError] =
        useState("");

    const [message, setMessage] =
        useState("");

    const versionRef = useRef(0);

    const timerRef = useRef(null);

    const inputRef = useRef(null);

    const processing =
        status === "loading";

    const verified =
        status === "verified";

    const invalid =
        status === "error";


    // ======================================
    // CLEANUP
    // ======================================

    useEffect(() => {

        return () => {

            versionRef.current++;

            clearTimeout(timerRef.current);
        };

    }, []);


    // ======================================
    // CANCEL PREVIOUS VALIDATION
    // ======================================

    function cancelPending() {

        versionRef.current++;

        clearTimeout(timerRef.current);

        return versionRef.current;
    }


    // ======================================
    // PROCESSING STATUS
    // ======================================

    function startProcessing(text) {

        setStatus("loading");

        setError("");

        setMessage(text);

        onProcessingChange?.(true);
    }

    function finishProcessing(text) {

        setStatus("verified");

        setError("");

        setMessage(text);

        onProcessingChange?.(false);
    }

    function failProcessing(text) {

        setStatus("error");

        setError(text);

        setMessage("");

        // Block saving until the invalid
        // image is corrected or discarded.
        onProcessingChange?.(true);
    }


    // ======================================
    // SWITCH IMAGE SOURCE
    // ======================================

    function updateMethod(nextMethod) {

        if (
            disabled ||
            method === nextMethod
        ) {
            return;
        }

        cancelPending();

        setMethod(nextMethod);

        setStatus("idle");

        setError("");

        setMessage("");

        setUrl(
            value?.startsWith("https://")
                ? value
                : ""
        );

        onProcessingChange?.(false);
    }


    // ======================================
    // UPLOAD LOCAL IMAGE
    // ======================================

    async function handleUpload(event) {

        const file =
            event.target.files?.[0];

        event.target.value = "";

        if (!file || disabled) {
            return;
        }

        const version = cancelPending();

        startProcessing(
            "Optimizing your image..."
        );

        try {

            const result =
                await compressImage(file);

            if (
                version !== versionRef.current
            ) {
                return;
            }

            onChange(result);

            setUrl("");

            finishProcessing(
                "Image uploaded and verified."
            );

        } catch (exception) {

            if (
                version === versionRef.current
            ) {

                failProcessing(
                    exception.message ||
                    "Image upload failed."
                );
            }
        }
    }


    // ======================================
    // VERIFY IMAGE URL
    // ======================================

    async function verifyImageUrl(
        rawValue,
        version
    ) {

        if (
            version !== versionRef.current
        ) {
            return;
        }

        try {

            // Base64 image pasted from
            // a browser or search engine.
            if (
                /^data:image\//i.test(
                    rawValue
                )
            ) {

                const result =
                    await convertBase64Image(
                        rawValue
                    );

                if (
                    version !== versionRef.current
                ) {
                    return;
                }

                onChange(result);

                setUrl("");

                setMethod("upload");

                finishProcessing(
                    "Pasted image converted and verified."
                );

                return;
            }


            // Extract original URL from
            // Bing or Google Images.
            const normalized =
                normalizeAdminImageUrl(
                    rawValue
                );

            if (
                !normalized.startsWith("https://") ||
                !isAllowedImage(normalized)
            ) {

                throw new Error(
                    "Enter a valid public HTTPS image URL."
                );
            }


            // Verify that the URL actually
            // returns a displayable image.
            await loadImage(normalized);

            if (
                version !== versionRef.current
            ) {
                return;
            }

            // Store only the actual image URL.
            onChange(normalized);

            setUrl(normalized);

            const extracted =
                normalized !== rawValue.trim();

            finishProcessing(
                extracted
                    ? "Direct image URL extracted and verified."
                    : "Image verified successfully."
            );

        } catch (exception) {

            if (
                version === versionRef.current
            ) {

                failProcessing(
                    exception.message ||
                    "Unable to verify image."
                );
            }
        }
    }


    // ======================================
    // HANDLE URL INPUT
    // ======================================

    function handleUrlChange(nextValue) {

        if (disabled) {
            return;
        }

        const version = cancelPending();

        const rawValue =
            nextValue.trim();

        const base64 =
            /^data:image\//i.test(rawValue);

        // Avoid rendering a long Base64
        // string inside the input field.
        setUrl(
            base64
                ? ""
                : nextValue.slice(0, 16384)
        );

        setError("");

        setMessage("");

        if (!rawValue) {

            setStatus("idle");

            onChange(null);

            onProcessingChange?.(false);

            return;
        }

        if (
            rawValue.length >
            (
                base64
                    ? Math.ceil(MAX_FILE_SIZE / 3) * 4 + 128
                    : 16384
            )
        ) {

            failProcessing(
                "The image or URL is too large."
            );

            return;
        }

        startProcessing(
            base64
                ? "Converting pasted image..."
                : "Checking image URL..."
        );

        // Prevent a new network request for
        // every character typed.
        timerRef.current = setTimeout(() => {

            verifyImageUrl(
                rawValue,
                version
            );

        }, 450);
    }


    // ======================================
    // HANDLE IMAGE PASTE
    // ======================================

    async function handlePaste(event) {

        const clipboard =
            event.clipboardData;

        const items =
            Array.from(
                clipboard?.items || []
            );

        const imageItem =
            items.find(item =>
                item.type.startsWith(
                    "image/"
                )
            );

        if (imageItem && !disabled) {

            const file =
                imageItem.getAsFile();

            if (!file) {
                return;
            }

            event.preventDefault();

            const version =
                cancelPending();

            startProcessing(
                "Processing pasted image..."
            );

            try {

                const result =
                    await compressImage(file);

                if (
                    version !==
                    versionRef.current
                ) {
                    return;
                }

                onChange(result);

                setUrl("");

                setMethod("upload");

                finishProcessing(
                    "Pasted image verified successfully."
                );

            } catch (exception) {

                if (
                    version ===
                    versionRef.current
                ) {

                    failProcessing(
                        exception.message ||
                        "Unable to paste image."
                    );
                }
            }

            return;
        }

        const text =
            clipboard?.getData("text");

        if (text && !disabled) {

            event.preventDefault();

            handleUrlChange(text);
        }
    }


    // ======================================
    // RESET IMAGE
    // ======================================

    function removeImage() {

        cancelPending();

        setUrl("");

        setError("");

        setMessage("");

        setStatus("idle");

        onChange(null);

        onProcessingChange?.(false);
    }


    // ======================================
    // UI
    // ======================================

    return (

        <div className="amp-picker amp-smart-picker">

            {/* HEADER */}

            <div className="amp-heading">

                <strong>Image</strong>

                {(
                    value ||
                    url ||
                    invalid ||
                    processing
                ) && (

                    <button
                        type="button"
                        className="amp-remove"
                        disabled={disabled}
                        onClick={removeImage}
                    >

                        <Trash2 size={15} />

                        Reset image

                    </button>

                )}

            </div>


            {/* SOURCE TABS */}

            <div className="amp-tabs">

                <button
                    type="button"
                    className={
                        method === "upload"
                            ? "active"
                            : ""
                    }
                    aria-pressed={
                        method === "upload"
                    }
                    disabled={disabled}
                    onClick={() =>
                        updateMethod("upload")
                    }
                >

                    <Upload size={17} />

                    Upload image

                </button>

                <button
                    type="button"
                    className={
                        method === "url"
                            ? "active"
                            : ""
                    }
                    aria-pressed={
                        method === "url"
                    }
                    disabled={disabled}
                    onClick={() =>
                        updateMethod("url")
                    }
                >

                    <Link2 size={17} />

                    Image URL

                </button>

            </div>


            {/* IMAGE PREVIEW */}

            <div
                className={
                    "amp-preview amp-smart-preview" +
                    (
                        processing
                            ? " amp-preview-loading"
                            : ""
                    ) +
                    (
                        verified
                            ? " amp-preview-verified"
                            : ""
                    )
                }
                aria-busy={processing}
            >

                <ManagementAvatar
                    type={type}
                    image={value}
                    name="Preview"
                    large
                />

                {processing && (

                    <div className="amp-preview-overlay">

                        <LoaderCircle
                            size={30}
                            className="amp-spin"
                        />

                        <span>
                            {message}
                        </span>

                    </div>

                )}

                {verified && (

                    <div className="amp-verified-badge">

                        <ShieldCheck size={15} />

                        Verified

                    </div>

                )}

            </div>


            {/* LOCAL UPLOAD */}

            {method === "upload" ? (

                <>

                    <input
                        ref={inputRef}
                        type="file"
                        accept="image/jpeg,image/png,image/webp"
                        hidden
                        disabled={
                            disabled || processing
                        }
                        onChange={handleUpload}
                    />

                    <button
                        type="button"
                        className="amp-upload-button"
                        disabled={
                            disabled || processing
                        }
                        onClick={() =>
                            inputRef.current?.click()
                        }
                    >

                        {processing ? (

                            <LoaderCircle
                                size={18}
                                className="amp-spin"
                            />

                        ) : (

                            <ImagePlus size={18} />

                        )}

                        {processing
                            ? "Processing image..."
                            : value
                                ? "Change image"
                                : "Choose image"
                        }

                    </button>

                    <small>
                        JPG, PNG or WebP · Maximum 5 MB
                    </small>

                </>

            ) : (

                /* SMART IMAGE URL */

                <div className="amp-url-field">

                    <label htmlFor={fieldId}>

                        Image URL

                    </label>

                    <input
                        id={fieldId}
                        type="text"
                        inputMode="url"
                        autoComplete="off"
                        spellCheck={false}
                        value={url}
                        placeholder="Paste an image or search URL"
                        disabled={disabled}
                        aria-invalid={invalid}
                        aria-describedby={
                            `${fieldId}-help`
                        }
                        onPaste={handlePaste}
                        onChange={event =>
                            handleUrlChange(
                                event.target.value
                            )
                        }
                    />

                    <small id={`${fieldId}-help`}>

                        Direct image, Bing and supported
                        Google Images links.

                    </small>

                </div>

            )}


            {/* SUCCESS MESSAGE */}

            {verified && message && (

                <div
                    className="amp-feedback amp-feedback-success"
                    role="status"
                >

                    <CheckCircle2 size={18} />

                    <span>
                        {message}
                    </span>

                </div>

            )}


            {/* ERROR MESSAGE */}

            {error && (

                <div
                    className="amp-error amp-smart-error"
                    role="alert"
                >

                    <AlertCircle size={18} />

                    <div>

                        <strong>
                            Image verification failed
                        </strong>

                        <span>
                            {error}
                        </span>

                        {value && (

                            <small>
                                Previous image retained.
                            </small>

                        )}

                    </div>

                </div>

            )}

        </div>

    );
}