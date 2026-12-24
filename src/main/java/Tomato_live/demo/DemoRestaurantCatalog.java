package Tomato_live.demo;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
public class DemoRestaurantCatalog {

    public List<RestaurantSeed> getRestaurants() {

        return List.of(

                new RestaurantSeed(

                        "royal-kitchen",
                        "Tomato Royal Kitchen",
                        "North Indian",
                        "Authentic Indian meals and delicious curries",
                        0.006,
                        0.004,
                        45,

                        List.of(

                                item("paneer-butter-masala",
                                        "Paneer Butter Masala",
                                        "Creamy tomato gravy with soft paneer",
                                        "Main Course", 189, true),

                                item("dal-makhani",
                                        "Dal Makhani",
                                        "Slow cooked black lentils",
                                        "Main Course", 149, true),

                                item("butter-naan",
                                        "Butter Naan",
                                        "Soft naan topped with butter",
                                        "Breads", 39, true),

                                item("veg-biryani",
                                        "Veg Biryani",
                                        "Aromatic rice with vegetables",
                                        "Rice", 159, true),

                                item("chicken-biryani",
                                        "Chicken Biryani",
                                        "Spiced chicken and basmati rice",
                                        "Rice", 219, false),

                                item("royal-thali",
                                        "Royal Veg Thali",
                                        "Complete Indian meal",
                                        "Combos", 249, true)
                        )
                ),


                new RestaurantSeed(

                        "pizza-planet",
                        "Pizza Planet",
                        "Italian",
                        "Freshly baked pizzas and creamy pasta",
                        -0.005,
                        0.008,
                        60,

                        List.of(

                                item("margherita",
                                        "Margherita Pizza",
                                        "Classic tomato and mozzarella pizza",
                                        "Pizza", 149, true),

                                item("farmhouse",
                                        "Farmhouse Pizza",
                                        "Pizza loaded with fresh vegetables",
                                        "Pizza", 249, true),

                                item("paneer-pizza",
                                        "Paneer Tikka Pizza",
                                        "Spicy paneer and cheese pizza",
                                        "Pizza", 279, true),

                                item("chicken-pizza",
                                        "Chicken Supreme Pizza",
                                        "Chicken, cheese and vegetables",
                                        "Pizza", 329, false),

                                item("garlic-bread",
                                        "Garlic Bread",
                                        "Freshly baked garlic bread",
                                        "Sides", 99, true),

                                item("white-pasta",
                                        "White Sauce Pasta",
                                        "Pasta in creamy white sauce",
                                        "Pasta", 179, true)
                        )
                ),


                new RestaurantSeed(

                        "burger-junction",
                        "Burger Junction",
                        "Fast Food",
                        "Loaded burgers, fries and refreshing drinks",
                        0.009,
                        -0.006,
                        30,

                        List.of(

                                item("aloo-burger",
                                        "Aloo Tikki Burger",
                                        "Crispy potato patty burger",
                                        "Burgers", 79, true),

                                item("cheese-burger",
                                        "Double Cheese Burger",
                                        "Vegetable patty with extra cheese",
                                        "Burgers", 129, true),

                                item("chicken-burger",
                                        "Crispy Chicken Burger",
                                        "Crispy chicken with fresh lettuce",
                                        "Burgers", 169, false),

                                item("fries",
                                        "French Fries",
                                        "Golden crispy potato fries",
                                        "Sides", 89, true),

                                item("burger-combo",
                                        "Classic Burger Combo",
                                        "Veg burger, fries and cold drink",
                                        "Combos", 199, true),

                                item("cold-coffee",
                                        "Cold Coffee",
                                        "Chilled creamy coffee",
                                        "Beverages", 99, true)
                        )
                ),


                new RestaurantSeed(

                        "south-spice",
                        "South Spice",
                        "South Indian",
                        "Traditional dosas and South Indian meals",
                        -0.008,
                        -0.005,
                        35,

                        List.of(

                                item("masala-dosa",
                                        "Masala Dosa",
                                        "Crispy dosa with potato filling",
                                        "Dosa", 119, true),

                                item("plain-dosa",
                                        "Plain Dosa",
                                        "Classic crispy rice dosa",
                                        "Dosa", 89, true),

                                item("idli",
                                        "Idli Sambhar",
                                        "Steamed idlis with sambhar",
                                        "Breakfast", 79, true),

                                item("vada",
                                        "Medu Vada",
                                        "Crispy lentil fritters",
                                        "Breakfast", 89, true),

                                item("uttapam",
                                        "Onion Uttapam",
                                        "Soft pancake topped with onions",
                                        "Main Course", 129, true),

                                item("south-thali",
                                        "South Indian Thali",
                                        "Traditional complete South Indian meal",
                                        "Combos", 199, true)
                        )
                ),


                new RestaurantSeed(

                        "dragon-bowl",
                        "Dragon Bowl",
                        "Chinese",
                        "Indo-Chinese street food and noodles",
                        0.003,
                        0.011,
                        40,

                        List.of(

                                item("hakka-noodles",
                                        "Veg Hakka Noodles",
                                        "Stir fried noodles and vegetables",
                                        "Noodles", 139, true),

                                item("fried-rice",
                                        "Veg Fried Rice",
                                        "Wok tossed rice with vegetables",
                                        "Rice", 129, true),

                                item("manchurian",
                                        "Veg Manchurian",
                                        "Vegetable balls in spicy gravy",
                                        "Main Course", 159, true),

                                item("chicken-noodles",
                                        "Chicken Noodles",
                                        "Noodles with seasoned chicken",
                                        "Noodles", 189, false),

                                item("spring-roll",
                                        "Spring Rolls",
                                        "Crispy vegetable rolls",
                                        "Starters", 99, true),

                                item("momos",
                                        "Steamed Veg Momos",
                                        "Steamed vegetable dumplings",
                                        "Starters", 109, true)
                        )
                ),


                new RestaurantSeed(

                        "sweet-stories",
                        "Sweet Stories",
                        "Desserts",
                        "Sweet treats and refreshing beverages",
                        -0.002,
                        -0.010,
                        25,

                        List.of(

                                item("brownie",
                                        "Chocolate Brownie",
                                        "Rich chocolate brownie",
                                        "Desserts", 119, true),

                                item("ice-cream",
                                        "Vanilla Ice Cream",
                                        "Creamy vanilla ice cream",
                                        "Ice Cream", 79, true),

                                item("gulab-jamun",
                                        "Gulab Jamun",
                                        "Traditional Indian sweet",
                                        "Desserts", 69, true),

                                item("chocolate-shake",
                                        "Chocolate Shake",
                                        "Thick chocolate milkshake",
                                        "Beverages", 129, true),

                                item("waffle",
                                        "Chocolate Waffle",
                                        "Crispy waffle with chocolate sauce",
                                        "Desserts", 159, true),

                                item("dessert-combo",
                                        "Dessert Celebration Combo",
                                        "Brownie, ice cream and milkshake",
                                        "Combos", 249, true)
                        )
                )
        );
    }


    private MenuItemSeed item(

            String key,
            String name,
            String description,
            String category,
            int price,
            boolean vegetarian

    ) {

        return new MenuItemSeed(

                key,
                name,
                description,
                category,
                BigDecimal.valueOf(price).setScale(2),
                vegetarian
        );
    }


    public record RestaurantSeed(

            String key,

            String name,

            String cuisine,

            String description,

            double latitudeOffset,

            double longitudeOffset,

            int preparationSeconds,

            List<MenuItemSeed> menuItems

    ) {

        public RestaurantSeed {

            menuItems = List.copyOf(menuItems);
        }
    }


    public record MenuItemSeed(

            String key,

            String name,

            String description,

            String category,

            BigDecimal price,

            boolean vegetarian

    ) {
    }
}