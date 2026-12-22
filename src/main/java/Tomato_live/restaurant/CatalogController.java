package Tomato_live.restaurant;

import com.fasterxml.jackson.annotation.JsonAlias;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.HttpStatus;

import org.springframework.security.core.annotation
        .AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/catalog")
public class CatalogController {

    private final CatalogQueryService catalogQueryService;

    private final CatalogCheckoutService checkoutService;

    public CatalogController(

            CatalogQueryService catalogQueryService,

            CatalogCheckoutService checkoutService
    ) {

        this.catalogQueryService = catalogQueryService;

        this.checkoutService = checkoutService;
    }

    @GetMapping("/food")
    public List<CatalogQueryService.CatalogItem>
    searchFood(

            @RequestParam(required = false)
            String search,

            @RequestParam(required = false)
            String category,

            @RequestParam(required = false)
            UUID restaurantId,

            @RequestParam(required = false)
            Boolean vegetarian,

            @RequestParam(defaultValue = "20")
            int limit,

            @RequestParam(defaultValue = "0")
            int offset

    ) {

        return catalogQueryService.searchFood(

                search,

                category,

                restaurantId,

                vegetarian,

                limit,

                offset
        );
    }

    @GetMapping("/restaurants")
    public List<CatalogQueryService.RestaurantSummary>
    getRestaurants(

            @RequestParam(defaultValue = "20")
            int limit,

            @RequestParam(defaultValue = "0")
            int offset

    ) {

        return catalogQueryService.findRestaurants(
                limit,
                offset
        );
    }

    @GetMapping("/restaurants/{id}/menu")
    public List<CatalogQueryService.CatalogItem>
    getRestaurantMenu(

            @PathVariable UUID id,

            @RequestParam(defaultValue = "20")
            int limit,

            @RequestParam(defaultValue = "0")
            int offset

    ) {

        return catalogQueryService.searchFood(

                null,

                null,

                id,

                null,

                limit,

                offset
        );
    }

    @GetMapping("/categories")
    public List<String> getCategories() {

        return catalogQueryService.findCategories();
    }

    @PostMapping("/quote")
    public RestaurantSelectionService.RestaurantQuote
    getQuote(

            @Valid @RequestBody
            QuoteRequest request,

            @AuthenticationPrincipal
            Jwt jwt

    ) {

        requireCustomer(jwt);

        List<RestaurantSelectionService.RequestedItem>
                requestedItems = request.items()

                .stream()

                .map(item ->

                        new RestaurantSelectionService
                                .RequestedItem(

                                item.menuItemId(),

                                item.quantity()
                        )
                )

                .toList();

        return checkoutService.createQuote(

                request.restaurantId(),

                requestedItems,

                request.deliveryLat(),

                request.deliveryLng()
        );
    }

    private void requireCustomer(Jwt jwt) {

        if (jwt == null) {

            throw new ResponseStatusException(

                    HttpStatus.UNAUTHORIZED,

                    "Authentication required"
            );
        }

        if (!"CUSTOMER".equals(
                jwt.getClaimAsString("role")
        )) {

            throw new ResponseStatusException(

                    HttpStatus.FORBIDDEN,

                    "Only customers can request checkout quotes"
            );
        }
    }

    public record QuoteRequest(

            @JsonAlias("restaurant_id")
            UUID restaurantId,

            @NotNull
            @DecimalMin("-90.0")
            @DecimalMax("90.0")
            @JsonAlias("delivery_lat")
            Double deliveryLat,

            @NotNull
            @DecimalMin("-180.0")
            @DecimalMax("180.0")
            @JsonAlias("delivery_lng")
            Double deliveryLng,

            @NotEmpty
            @Size(max = 50)
            @Valid
            List<@NotNull QuoteItem> items

    ) {
    }

    public record QuoteItem(

            @NotNull
            @JsonAlias("menu_item_id")
            UUID menuItemId,

            @NotNull
            @Min(1)
            @Max(50)
            Integer quantity

    ) {
    }
}