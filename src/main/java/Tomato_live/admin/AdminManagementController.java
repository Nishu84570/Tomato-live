package Tomato_live.admin;

import jakarta.validation.Valid;

import jakarta.validation.constraints.*;

import org.springframework.http.HttpStatus;

import org.springframework.security.access.prepost.PreAuthorize;

import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

import java.util.List;
import java.util.Map;
import java.util.UUID;


@RestController

@RequestMapping("/api/admin/management")

@PreAuthorize("hasRole('ADMIN')")

public class AdminManagementController {

    private final AdminActorService actorService;

    private final AdminMenuService menuService;


    public AdminManagementController(

            AdminActorService actorService,

            AdminMenuService menuService

    ) {

        this.actorService = actorService;

        this.menuService = menuService;
    }


    // ==========================================
    // RESTAURANT MANAGEMENT
    // ==========================================

    @GetMapping("/restaurants")
    public List<Map<String, Object>>
    getRestaurants() {

        return actorService.listRestaurants();
    }


    @PostMapping("/restaurants")

    @ResponseStatus(HttpStatus.CREATED)

    public Map<String, Object> addRestaurant(

            @Valid

            @RequestBody

            RestaurantRequest request

    ) {

        return actorService.createRestaurant(

                request.name(),

                request.password(),

                request.lat(),

                request.lng(),

                request.preparationSeconds()
        );
    }


    @DeleteMapping("/restaurants/{id}")

    @ResponseStatus(HttpStatus.NO_CONTENT)

    public void removeRestaurant(

            @PathVariable UUID id

    ) {

        actorService.removeRestaurant(id);
    }


    @PostMapping("/restaurants/{id}/restore")

    @ResponseStatus(HttpStatus.NO_CONTENT)

    public void restoreRestaurant(

            @PathVariable UUID id

    ) {

        actorService.restoreRestaurant(id);
    }


    // ==========================================
    // RIDER MANAGEMENT
    // ==========================================

    @GetMapping("/riders")

    public List<Map<String, Object>> getRiders() {

        return actorService.listRiders();
    }


    @PostMapping("/riders")

    @ResponseStatus(HttpStatus.CREATED)

    public Map<String, Object> addRider(

            @Valid

            @RequestBody

            RiderRequest request

    ) {

        return actorService.createRider(

                request.name(),

                request.password(),

                request.lat(),

                request.lng(),

                request.speedKmh()
        );
    }


    @DeleteMapping("/riders/{id}")

    @ResponseStatus(HttpStatus.NO_CONTENT)

    public void removeRider(

            @PathVariable UUID id

    ) {

        actorService.removeRider(id);
    }


    @PostMapping("/riders/{id}/restore")

    @ResponseStatus(HttpStatus.NO_CONTENT)

    public void restoreRider(

            @PathVariable UUID id

    ) {

        actorService.restoreRider(id);
    }


    // ==========================================
    // FOOD MANAGEMENT
    // ==========================================

    @GetMapping("/food")

    public List<Map<String, Object>> getFood() {

        return menuService.listFood();
    }


    @PostMapping("/food")

    @ResponseStatus(HttpStatus.CREATED)

    public Map<String, Object> addFood(

            @Valid

            @RequestBody

            FoodRequest request

    ) {

        return menuService.addFood(

                request.restaurantId(),

                request.foodKey(),

                request.name(),

                request.description(),

                request.category(),

                request.price(),

                request.preparationSeconds(),

                request.vegetarian(),

                request.image()
        );
    }


    @DeleteMapping("/food/{id}")

    @ResponseStatus(HttpStatus.NO_CONTENT)

    public void removeFood(

            @PathVariable UUID id

    ) {

        menuService.removeFood(id);
    }


    @PostMapping("/food/{id}/restore")

    @ResponseStatus(HttpStatus.NO_CONTENT)

    public void restoreFood(

            @PathVariable UUID id

    ) {

        menuService.restoreFood(id);
    }


    // ==========================================
    // RESTAURANT REQUEST
    // ==========================================

    public record RestaurantRequest(

            @NotBlank

            @Size(max = 100)

            String name,


            @NotBlank

            @Size(min = 12, max = 72)

            String password,


            @NotNull

            @DecimalMin("-90.0")

            @DecimalMax("90.0")

            Double lat,


            @NotNull

            @DecimalMin("-180.0")

            @DecimalMax("180.0")

            Double lng,


            @NotNull

            @Min(5)

            @Max(7200)

            Integer preparationSeconds

    ) {
    }


    // ==========================================
    // RIDER REQUEST
    // ==========================================

    public record RiderRequest(

            @NotBlank

            @Size(max = 100)

            String name,


            @NotBlank

            @Size(min = 12, max = 72)

            String password,


            @NotNull

            @DecimalMin("-90.0")

            @DecimalMax("90.0")

            Double lat,


            @NotNull

            @DecimalMin("-180.0")

            @DecimalMax("180.0")

            Double lng,


            @NotNull

            @DecimalMin("1.0")

            @DecimalMax("100.0")

            Double speedKmh

    ) {
    }


    // ==========================================
    // FOOD REQUEST
    // ==========================================

    public record FoodRequest(

            @NotNull

            UUID restaurantId,


            @Size(max = 100)

            String foodKey,


            @NotBlank

            @Size(max = 150)

            String name,


            @Size(max = 1000)

            String description,


            @NotBlank

            @Size(max = 80)

            String category,


            @NotNull

            @DecimalMin("0.01")

            @Digits(integer = 10, fraction = 2)

            BigDecimal price,


            @NotNull

            @Min(5)

            @Max(7200)

            Integer preparationSeconds,


            @NotNull

            Boolean vegetarian,


            @NotBlank

            @Size(max = 180000)

            String image

    ) {
    }
}