import { useState } from "react";
import { Utensils } from "lucide-react";

import "../styles/components/FoodImage.css";

const FOOD_KEYS = new Set([
    "paneer-butter-masala",
    "dal-makhani",
    "butter-naan",
    "veg-biryani",
    "chicken-biryani",
    "royal-thali",

    "margherita",
    "farmhouse",
    "paneer-pizza",
    "chicken-pizza",
    "garlic-bread",
    "white-pasta",

    "aloo-burger",
    "cheese-burger",
    "chicken-burger",
    "fries",
    "burger-combo",
    "cold-coffee",

    "masala-dosa",
    "plain-dosa",
    "idli",
    "vada",
    "uttapam",
    "south-thali",

    "hakka-noodles",
    "fried-rice",
    "manchurian",
    "chicken-noodles",
    "spring-roll",
    "momos",

    "brownie",
    "ice-cream",
    "gulab-jamun",
    "chocolate-shake",
    "waffle",
    "dessert-combo"
]);

const COLLECTION_IMAGES = {
    pizza: "margherita",
    biryani: "veg-biryani",
    burgers: "aloo-burger",
    "south indian": "masala-dosa",
    chinese: "hakka-noodles",
    desserts: "brownie"
};

function getImageSources(item) {
    const foodKey =
        item.foodKey
        || COLLECTION_IMAGES[
            String(item.name || "").trim().toLowerCase()
        ];

    const localImage = FOOD_KEYS.has(foodKey)
        ? `${import.meta.env.BASE_URL}food/${foodKey}.jpg`
        : null;

    return [...new Set([
        localImage,
        item.imageUrl
    ].filter(Boolean))];
}

function FoodVisual({
    sources,
    item,
    className,
    showDiet
}) {
    const [index, setIndex] = useState(0);

    const image = sources[index];

    return (
        <div className={`tl-local-photo ${className}`}>
            {image ? (
                <img
                    className="tl-local-photo-image"
                    src={image}
                    alt={item.name || "Food"}
                    loading="lazy"
                    decoding="async"
                    onError={() => setIndex(value => value + 1)}
                />
            ) : (
                <div className="tl-local-photo-fallback">
                    <Utensils size={36} strokeWidth={1.5} />

                    <span>{item.name || "Food"}</span>
                </div>
            )}

            {showDiet &&
             typeof item.vegetarian === "boolean" && (
                <span className={`tl-local-diet ${
                    item.vegetarian ? "veg" : "non-veg"
                }`}>
                    <span className="tl-local-diet-mark" />

                    {item.vegetarian ? "Veg" : "Non-veg"}
                </span>
            )}
        </div>
    );
}

export default function FoodImage({
    item = {},
    className = "",
    showDiet = true
}) {
    const sources = getImageSources(item);

    return (
        <FoodVisual
            key={sources.join("|")}
            sources={sources}
            item={item}
            className={className}
            showDiet={showDiet}
        />
    );
}