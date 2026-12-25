
const FOOD_IMAGES = {
    pizza: "photo-1513104890138-7c749659a591",
    burger: "photo-1568901346375-23c9450c58cd",
    biryani: "photo-1563379091339-03b21ab4a4f8",
    dosa: "photo-1630383249896-424e482df921",
    paneer: "photo-1631452180519-c014fe946bc7",
    pasta: "photo-1473093295043-cdd812d0e601",
    noodles: "photo-1569718212165-3a8278d5f624",
    sandwich: "photo-1528735602780-2552fd46c7af",
    chicken: "photo-1604908176997-125f25cc6f3d",
    fries: "photo-1573080496219-bb080dd4f877",
    dessert: "photo-1563805042-7684c019e1cb",
    coffee: "photo-1509042239860-f550ce710b93",
    salad: "photo-1512621776951-a57141f2eefd",
    rice: "photo-1512058564366-18510be2db19",
    cake: "photo-1578985545062-69928b1d9587"
};

const FOOD_TYPES = [
    ["pizza", /pizza/],
    ["burger", /burger/],
    ["biryani", /biryani/],
    ["dosa", /dosa/],
    ["paneer", /paneer/],
    ["pasta", /pasta|macaroni/],
    ["noodles", /noodle|chow mein|chowmein/],
    ["sandwich", /sandwich/],
    ["fries", /fries|french fry/],
    ["cake", /cake|pastry|brownie/],
    ["dessert", /dessert|ice cream|kulfi/],
    ["coffee", /coffee|cappuccino/],
    ["salad", /salad/],
    ["chicken", /chicken/],
    ["rice", /rice|pulao/]
];

export function getFoodType(item = {}) {
    const name = String(item.name || "").toLowerCase();
    const category = String(item.category || "").toLowerCase();

    const match =
        FOOD_TYPES.find(([, pattern]) => pattern.test(name)) ||
        FOOD_TYPES.find(([, pattern]) => pattern.test(category));

    return match ? match[0] : null;
}

export function getFallbackFoodImage(item) {
    const type = getFoodType(item);
    const photo = FOOD_IMAGES[type];

    if (!photo) return "";

    return `https://images.unsplash.com/${photo}?auto=format&fit=crop&w=640&q=80`;
}

export function getFoodImageSources(item = {}) {
    const original = String(item.imageUrl || "").trim();
    const fallback = getFallbackFoodImage(item);

    return [...new Set([original, fallback].filter(Boolean))];
}

export function getFoodEmoji(item = {}) {
    const type = getFoodType(item);

    const icons = {
        pizza: "🍕",
        burger: "🍔",
        biryani: "🍚",
        dosa: "🥞",
        paneer: "🍛",
        pasta: "🍝",
        noodles: "🍜",
        sandwich: "🥪",
        chicken: "🍗",
        fries: "🍟",
        dessert: "🍨",
        coffee: "☕",
        salad: "🥗",
        rice: "🍚",
        cake: "🍰"
    };

    return icons[type] || "🍽️";
}
