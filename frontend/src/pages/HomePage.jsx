import { useEffect, useState } from "react";

import {
    useNavigate,
} from "react-router-dom";

import {
    ArrowRight,
    CheckCircle2,
    ChevronLeft,
    ChevronRight,
    Clock3,
    CircleAlert,
    Minus,
    Plus,
    Search,
    ShoppingBag,
    Store,
    Utensils,
    X,
} from "lucide-react";

import api, { getApiError } from "../api/client";

import { formatCoins } from "../api/checkout";

import { useAuth } from "../context/AuthContext";

import { useCart } from "../context/CartContext";

import SmartFoodImage from "../components/FoodImage";

import { CheckoutDialog } from "./CheckoutPage";

import "../styles/pages/HomePage.css";

import "../styles/components/PurchaseFlow.css";

const PAGE_SIZE = 12;

const PHOTOS = {
    margherita: {
        file: "Margherita pizza.jpg",
        author: "Akahito Yamabe",
        license: "CC0 1.0",
    },

    "veg-biryani": {
        file: "Veg biryani with samosa.jpg",
        author: "Dhivya Bharathi Official",
        license: "CC BY-SA 4.0",
    },

    "aloo-burger": {
        file: "Veggie burger.jpg",
        author: "Semanticer",
        license: "CC BY-SA 3.0",
    },

    "masala-dosa": {
        file: "Masala dosa 01.jpg",
        author: "Marajozkee",
        license: "CC BY-SA 4.0",
    },

    "hakka-noodles": {
        file: "Hakka Noodles Veg.jpg",
        author: "Farhana Sayyed",
        license: "CC BY-SA 4.0",
    },

    brownie: {
        file: "Chocolate brownie.jpg",
        author: "Kumano3",
        license: "Public domain",
    },
};

const COLLECTIONS = [
    {
        name: "Pizza",
        search: "Pizza",
        foodKey: "margherita",
    },
    {
        name: "Biryani",
        search: "Biryani",
        foodKey: "veg-biryani",
    },
    {
        name: "Burgers",
        search: "Burger",
        foodKey: "aloo-burger",
    },
    {
        name: "South Indian",
        search: "South Spice",
        foodKey: "masala-dosa",
    },
    {
        name: "Chinese",
        search: "Noodles",
        foodKey: "hakka-noodles",
    },
    {
        name: "Desserts",
        search: "Dessert",
        foodKey: "brownie",
    },
];

function photoUrl(foodKey) {
    const photo = PHOTOS[foodKey];

    if (!photo) return "";

    return (
        "https://commons.wikimedia.org/wiki/Special:FilePath/" +
        encodeURIComponent(photo.file) +
        "?width=640"
    );
}

function withFoodImage(item) {
    return {
        ...item,

        imageUrl:
            item.imageUrl ||
            photoUrl(item.foodKey),
    };
}

function QuantityControl({
    quantity,
    onAdd,
    onRemove,
    disabled = false,
}) {
    return (
        <div className="tl-quantity">
            <button
                type="button"
                aria-label="Decrease quantity"
                disabled={disabled}
                onClick={onRemove}
            >
                <Minus size={15} />
            </button>

            <strong>{quantity}</strong>

            <button
                type="button"
                aria-label="Increase quantity"
                disabled={disabled}
                onClick={onAdd}
            >
                <Plus size={15} />
            </button>
        </div>
    );
}

function FoodCard({
    item,
    onAdd,
    onBuy,
}) {
    const { user } = useAuth();

    const {
        getQuantity,
        removeItem,
        cartLocked,
    } = useCart();

    const quantity =
        getQuantity(item.id);

    const canOrder =
        !user ||
        user.role === "CUSTOMER";

    return (
        <article className="tl-food-card">
            <div className="tl-card-media">
                <SmartFoodImage
                    item={withFoodImage(item)}
                />
            </div>

            <div className="tl-card-body">
                <span className="tl-card-meta">
                    {item.category}
                </span>

                <h3>{item.name}</h3>

                <div className="tl-restaurant-name">
                    <Store size={13} />

                    <span>
                        {item.restaurantName}
                    </span>
                </div>

                <p className="tl-card-description">
                    {item.description}
                </p>

                <div className="tl-prep-time">
                    <Clock3 size={14} />

                    {Math.max(
                        1,
                        Math.ceil(
                            Number(
                                item.preparationSeconds || 0
                            ) / 60
                        )
                    )} min preparation
                </div>

                <div className="tl-card-footer">
                    <strong className="tl-price">
                        {formatCoins(item.price)}
                        <small> TC</small>
                    </strong>
                </div>

                {canOrder && (
                    <div className="pf-food-actions">
                        {quantity > 0 ? (
                            <QuantityControl
                                quantity={quantity}
                                disabled={cartLocked}
                                onAdd={() =>
                                    onAdd(item)
                                }
                                onRemove={() =>
                                    removeItem(item.id)
                                }
                            />
                        ) : (
                            <button
                                type="button"
                                className="tl-add-button"
                                disabled={cartLocked}
                                onClick={() =>
                                    onAdd(item)
                                }
                            >
                                <Plus size={16} />
                                Add
                            </button>
                        )}

                        <button
                            type="button"
                            className="pf-buy-button"
                            onClick={() =>
                                onBuy(item)
                            }
                        >
                            <ShoppingBag size={16} />
                            Buy now
                        </button>
                    </div>
                )}
            </div>
        </article>
    );
}

function PhotoCredits() {
    return (
        <details className="tl-photo-credits">
            <summary>
                Food photography credits
            </summary>

            <p>
                Food photographs are illustrative.
                Some images are provided by
                Wikimedia Commons and Unsplash.
            </p>

            {Object.values(PHOTOS).map(photo => (
                <div key={photo.file}>
                    <a
                        href={
                            "https://commons.wikimedia.org/wiki/File:" +
                            encodeURIComponent(photo.file)
                        }
                        target="_blank"
                        rel="noreferrer"
                    >
                        {photo.file}
                    </a>

                    {" — "}

                    {photo.author}

                    {" / "}

                    {photo.license}

                    {" (display cropped)"}
                </div>
            ))}
        </details>
    );
}

export default function HomePage() {
    const navigate = useNavigate();

    const { user } = useAuth();

    const {
        cartLocked,
        pendingCheckout,
        addItem,
    } = useCart();

    const [foods, setFoods] = useState([]);
    const [categories, setCategories] = useState([]);
    const [restaurants, setRestaurants] = useState([]);

    const [search, setSearch] = useState("");
    const [query, setQuery] = useState("");

    const [category, setCategory] = useState("");
    const [restaurant, setRestaurant] = useState("");
    const [diet, setDiet] = useState("all");

    const [page, setPage] = useState(0);
    const [hasNext, setHasNext] = useState(false);

    const [loading, setLoading] = useState(true);

    const [error, setError] = useState("");
    const [filterError, setFilterError] = useState("");

    const [reload, setReload] = useState(0);

    const [toast, setToast] = useState(null);

    const [buyItem, setBuyItem] = useState(null);

    const [checkoutOpen, setCheckoutOpen] =
        useState(false);

    useEffect(() => {
        const timer = setTimeout(() => {
            setQuery(search.trim());
            setPage(0);
        }, 300);

        return () => clearTimeout(timer);
    }, [search]);

    useEffect(() => {
        if (!toast) return;

        const timer = setTimeout(() => {
            setToast(null);
        }, 2800);

        return () => clearTimeout(timer);
    }, [toast]);

    useEffect(() => {
        const controller =
            new AbortController();

        setFilterError("");

        Promise.allSettled([
            api.get("/catalog/categories", {
                skipAuth: true,
                signal: controller.signal,
            }),

            api.get("/catalog/restaurants", {
                skipAuth: true,
                signal: controller.signal,
                params: { limit: 100 },
            }),
        ]).then(([
            categoryResult,
            restaurantResult,
        ]) => {
            if (controller.signal.aborted) return;

            if (
                categoryResult.status === "fulfilled"
            ) {
                const data =
                    categoryResult.value.data;

                setCategories(
                    Array.isArray(data) ? data : []
                );
            }

            if (
                restaurantResult.status === "fulfilled"
            ) {
                const data =
                    restaurantResult.value.data;

                setRestaurants(
                    Array.isArray(data)

                        ? data.filter(item =>
                            item.availableItems > 0
                        )

                        : []
                );
            }

            if (
                categoryResult.status === "rejected" ||
                restaurantResult.status === "rejected"
            ) {
                setFilterError(
                    "Some catalogue filters could not be loaded."
                );
            }
        });

        return () => controller.abort();
    }, [reload]);

    useEffect(() => {
        const controller =
            new AbortController();

        async function loadFood() {
            setLoading(true);
            setError("");

            try {
                const params = {
                    limit: PAGE_SIZE + 1,
                    offset: page * PAGE_SIZE,
                };

                if (query) {
                    params.search = query;
                }

                if (category) {
                    params.category = category;
                }

                if (restaurant) {
                    params.restaurantId = restaurant;
                }

                if (diet !== "all") {
                    params.vegetarian = diet === "veg";
                }

                const response = await api.get(
                    "/catalog/food",
                    {
                        params,
                        skipAuth: true,
                        signal: controller.signal,
                    }
                );

                if (controller.signal.aborted) return;

                if (!Array.isArray(response.data)) {
                    throw new Error(
                        "Invalid catalogue response."
                    );
                }

                setHasNext(
                    response.data.length > PAGE_SIZE
                );

                setFoods(
                    response.data.slice(0, PAGE_SIZE)
                );
            } catch (exception) {
                if (!controller.signal.aborted) {
                    setFoods([]);
                    setHasNext(false);
                    setError(
                        getApiError(exception)
                    );
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);
                }
            }
        }

        loadFood();

        return () => controller.abort();

    }, [
        query,
        category,
        restaurant,
        diet,
        page,
        reload,
    ]);

    function resetFilters() {
        setSearch("");
        setQuery("");
        setCategory("");
        setRestaurant("");
        setDiet("all");
        setPage(0);
    }

    function selectCollection(collection) {
        setSearch(collection.search);
        setQuery(collection.search);
        setCategory("");
        setRestaurant("");
        setDiet("all");
        setPage(0);
    }

    function requireCustomer() {
        if (!user) {
            navigate("/login");
            return false;
        }

        return user.role === "CUSTOMER";
    }

    function handleAdd(item) {
        if (!requireCustomer()) return;

        const result =
            addItem(withFoodImage(item));

        setToast({
            type: result.ok
                ? "success"
                : "error",

            message: result.message,
        });

        // No cart panel opens here.
    }

    function handleBuy(item) {
        if (!requireCustomer()) return;

        if (cartLocked) {
            setToast({
                type: "error",

                message:
                    "Complete or cancel your saved checkout first.",
            });

            setBuyItem(null);
            setCheckoutOpen(true);

            return;
        }

        setToast(null);

        setBuyItem(
            withFoodImage(item)
        );

        setCheckoutOpen(true);
    }

    function closeCheckout() {
        setCheckoutOpen(false);
        setBuyItem(null);
    }

    return (
        <main className="tl-home">
            <section className="tl-collections">
                <div className="tl-section-heading">
                    <div>
                        <h2>
                            What's on your mind?
                        </h2>
                    </div>
                </div>

                <div className="tl-collection-grid">
                    {COLLECTIONS.map(collection => (
                        <button
                            type="button"
                            key={collection.name}
                            aria-pressed={
                                query === collection.search
                            }
                            onClick={() =>
                                selectCollection(collection)
                            }
                            className={`tl-collection ${
                                query === collection.search
                                    ? "active"
                                    : ""
                            }`}
                        >
                            <SmartFoodImage
                                item={{
                                    name: collection.name,
                                    category: collection.search,
                                    imageUrl:
                                        photoUrl(
                                            collection.foodKey
                                        ),
                                }}
                                showDiet={false}
                            />

                            <strong>
                                {collection.name}
                            </strong>
                        </button>
                    ))}
                </div>
            </section>

            <section
                id="food-menu"
                className="tl-menu-section"
            >
                <div className="tl-section-heading">
                    <div>
                        <h2>
                            {query

                                ? `Results for "${query}"`

                                : "Explore our menu"}
                        </h2>
                    </div>
                </div>

                <div className="tl-filter-bar">
                    <div className="tl-search">
                        <Search size={21} />

                        <input
                            type="search"
                            maxLength={100}
                            placeholder="Search food or restaurants..."
                            aria-label="Search food or restaurants"
                            value={search}
                            onChange={event =>
                                setSearch(event.target.value)
                            }
                        />

                        {search && (
                            <button
                                type="button"
                                className="tl-icon-button"
                                aria-label="Clear search"
                                onClick={() => {
                                    setSearch("");
                                    setQuery("");
                                    setPage(0);
                                }}
                            >
                                <X size={18} />
                            </button>
                        )}
                    </div>

                    <select
                        aria-label="Restaurant"
                        value={restaurant}
                        onChange={event => {
                            setRestaurant(event.target.value);
                            setPage(0);
                        }}
                    >
                        <option value="">
                            All restaurants
                        </option>

                        {restaurants.map(item => (
                            <option
                                key={item.id}
                                value={item.id}
                            >
                                {item.name}
                            </option>
                        ))}
                    </select>

                    <select
                        aria-label="Diet preference"
                        value={diet}
                        onChange={event => {
                            setDiet(event.target.value);
                            setPage(0);
                        }}
                    >
                        <option value="all">
                            All food
                        </option>

                        <option value="veg">
                            Vegetarian
                        </option>

                        <option value="nonveg">
                            Non-vegetarian
                        </option>
                    </select>
                </div>

                <div className="tl-category-bar">
                    <button
                        type="button"
                        className={
                            !category ? "active" : ""
                        }
                        aria-pressed={!category}
                        onClick={() => {
                            setCategory("");
                            setPage(0);
                        }}
                    >
                        All dishes
                    </button>

                    {categories.map(item => (
                        <button
                            type="button"
                            key={item}
                            aria-pressed={
                                category === item
                            }
                            className={
                                category === item
                                    ? "active"
                                    : ""
                            }
                            onClick={() => {
                                setCategory(item);
                                setPage(0);
                            }}
                        >
                            {item}
                        </button>
                    ))}
                </div>

                {filterError && (
                    <div
                        className="tl-warning"
                        role="status"
                    >
                        {filterError}
                    </div>
                )}

                <div className="tl-menu-layout">
                    <div className="tl-menu-content">
                        {loading ? (
                            <div
                                className="tl-food-grid"
                                aria-busy="true"
                            >
                                {Array.from(
                                    { length: 6 },
                                    (_, index) => (
                                        <div
                                            className="tl-skeleton"
                                            key={index}
                                        />
                                    )
                                )}
                            </div>

                        ) : error ? (
                            <div
                                className="tl-empty-state"
                                role="alert"
                            >
                                <Utensils size={42} />

                                <h3>
                                    Unable to load menu
                                </h3>

                                <p>{error}</p>

                                <button
                                    type="button"
                                    className="tl-add-button"
                                    onClick={() =>
                                        setReload(
                                            value => value + 1
                                        )
                                    }
                                >
                                    Try again
                                </button>
                            </div>

                        ) : foods.length === 0 ? (
                            <div className="tl-empty-state">
                                <Search size={40} />

                                <h3>No dishes found</h3>

                                <p>
                                    Try another search or
                                    change your filters.
                                </p>

                                <button
                                    type="button"
                                    className="tl-add-button"
                                    onClick={resetFilters}
                                >
                                    Reset filters
                                </button>
                            </div>

                        ) : (
                            <div className="tl-food-grid">
                                {foods.map(item => (
                                    <FoodCard
                                        key={item.id}
                                        item={item}
                                        onAdd={handleAdd}
                                        onBuy={handleBuy}
                                    />
                                ))}
                            </div>
                        )}

                        {(foods.length > 0 || page > 0) && (
                            <div className="tl-pagination">
                                <button
                                    type="button"
                                    disabled={
                                        loading || page === 0
                                    }
                                    onClick={() =>
                                        setPage(
                                            value => value - 1
                                        )
                                    }
                                >
                                    <ChevronLeft size={18} />

                                    Previous
                                </button>

                                <span>
                                    Page {page + 1}
                                </span>

                                <button
                                    type="button"
                                    disabled={
                                        loading ||
                                        !hasNext ||
                                        (page + 1) * PAGE_SIZE >
                                            10000
                                    }
                                    onClick={() =>
                                        setPage(
                                            value => value + 1
                                        )
                                    }
                                >
                                    Next

                                    <ChevronRight size={18} />
                                </button>
                            </div>
                        )}
                    </div>
                </div>
            </section>

            {toast && (
                <div
                    role={
                        toast.type === "error"
                            ? "alert"
                            : "status"
                    }
                    className={`pf-toast ${toast.type}`}
                >
                    {toast.type === "success" ? (
                        <CheckCircle2 size={22} />
                    ) : (
                        <CircleAlert size={22} />
                    )}

                    <span>
                        {toast.message}
                    </span>

                    <button
                        type="button"
                        className="pf-icon-button"
                        aria-label="Dismiss message"
                        onClick={() =>
                            setToast(null)
                        }
                    >
                        <X size={17} />
                    </button>
                </div>
            )}

            {checkoutOpen && (
                <CheckoutDialog
                    directItem={
                        pendingCheckout
                            ? null
                            : buyItem
                    }
                    onClose={closeCheckout}
                />
            )}

            <PhotoCredits />
        </main>
    );
}