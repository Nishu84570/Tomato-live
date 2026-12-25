/**
 * Extracts direct image URLs from supported
 * image search result links.
 */

export function normalizeAdminImageUrl(raw) {
    const value =
        typeof raw === "string"
            ? raw.trim()
            : "";

    if (!value) {
        return "";
    }

    let url;

    try {
        url = new URL(value);
    } catch {
        return value;
    }

    if (
        url.protocol !== "https:" ||
        url.username ||
        url.password
    ) {
        return value;
    }

    const host = url.hostname.toLowerCase();

    let candidate = null;

    // Bing Images
    if (
        (
            host === "bing.com" ||
            host.endsWith(".bing.com")
        ) &&
        url.pathname.startsWith("/images/")
    ) {
        candidate =
            url.searchParams.get("mediaurl") ||
            url.searchParams.get("imgurl");
    }

    // Google Images
    else if (
        /^(?:www\.|images\.)?google\.(?:com|co\.in|co\.uk|[a-z]{2}|com\.[a-z]{2})$/.test(host) &&
        url.pathname === "/imgres"
    ) {
        candidate =
            url.searchParams.get("imgurl");
    }

    // Direct image URL
    if (!candidate) {
        return value;
    }

    try {
        const image = new URL(candidate);

        if (
            image.protocol !== "https:" ||
            image.username ||
            image.password
        ) {
            return value;
        }

        // Remove forced download parameter
        // from Pexels image links.
        if (
            image.hostname ===
            "images.pexels.com"
        ) {
            image.searchParams.delete("dl");
        }

        return image.href;

    } catch {
        return value;
    }
}

export default normalizeAdminImageUrl;