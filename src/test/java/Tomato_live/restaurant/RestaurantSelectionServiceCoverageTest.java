package Tomato_live.restaurant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RestaurantSelectionServiceCoverageTest {

    @Mock
    private MenuCatalogRepository repository;

    private RestaurantSelectionService service;

    private UUID restaurantA;
    private UUID restaurantB;
    private UUID itemId;

    private static final double LAT = 28.9845;
    private static final double LNG = 77.7064;

    @BeforeEach
    void setUp() {

        service = new RestaurantSelectionService(repository);

        restaurantA = UUID.randomUUID();
        restaurantB = UUID.randomUUID();
        itemId = UUID.randomUUID();
    }

    @Test
    void shouldSelectRestaurantWithLowerOverallScore() {

        MenuItem first = item(
                itemId, restaurantA,
                "pizza", "200.00", 600
        );

        MenuItem second = item(
                UUID.randomUUID(), restaurantB,
                "pizza", "210.00", 120
        );

        prepareItems(first);

        prepareCandidates(
                candidate(first, LAT, LNG, 0),
                candidate(second, LAT, LNG, 0)
        );

        var quote = service.selectRestaurant(
                null, request(1), LAT, LNG
        );

        assertEquals(
                restaurantB,
                quote.restaurantId()
        );

        assertEquals(
                new BigDecimal("210.00"),
                quote.total()
        );
    }

    @Test
    void shouldPreferCloserRestaurantWhenOtherFactorsMatch() {

        MenuItem first = item(
                itemId, restaurantA,
                "pizza", "200.00", 120
        );

        MenuItem second = item(
                UUID.randomUUID(), restaurantB,
                "pizza", "200.00", 120
        );

        prepareItems(first);

        prepareCandidates(
                candidate(first, LAT + 0.03, LNG, 0),
                candidate(second, LAT, LNG, 0)
        );

        var quote = service.selectRestaurant(
                null, request(1), LAT, LNG
        );

        assertEquals(
                restaurantB,
                quote.restaurantId()
        );
    }

    @Test
    void shouldAvoidRestaurantWithHigherWorkload() {

        MenuItem first = item(
                itemId, restaurantA,
                "pizza", "200.00", 120
        );

        MenuItem second = item(
                UUID.randomUUID(), restaurantB,
                "pizza", "200.00", 120
        );

        prepareItems(first);

        prepareCandidates(
                candidate(first, LAT, LNG, 20),
                candidate(second, LAT, LNG, 1)
        );

        var quote = service.selectRestaurant(
                null, request(1), LAT, LNG
        );

        assertEquals(
                restaurantB,
                quote.restaurantId()
        );

        assertEquals(1, quote.activeOrders());
    }

    @Test
    void shouldCalculateTotalUsingServerSidePrices() {

        MenuItem first = item(
                itemId, restaurantA,
                "pizza", "199.50", 120
        );

        prepareItems(first);

        prepareCandidates(
                candidate(first, LAT, LNG, 0)
        );

        var quote = service.selectRestaurant(
                null, request(3), LAT, LNG
        );

        assertEquals(
                new BigDecimal("598.50"),
                quote.total()
        );

        assertEquals(
                3,
                quote.items().getFirst().quantity()
        );
    }

    @Test
    void shouldIncludeWorkloadInPreparationTime() {

        MenuItem first = item(
                itemId, restaurantA,
                "pizza", "200.00", 120
        );

        prepareItems(first);

        prepareCandidates(
                candidate(first, LAT, LNG, 3)
        );

        var quote = service.selectRestaurant(
                null, request(1), LAT, LNG
        );

        assertEquals(
                210,
                quote.preparationSeconds()
        );
    }

    @Test
    void shouldCapWorkloadDelayAtNineHundredSeconds() {

        MenuItem first = item(
                itemId, restaurantA,
                "pizza", "200.00", 120
        );

        prepareItems(first);

        prepareCandidates(
                candidate(first, LAT, LNG, 100)
        );

        var quote = service.selectRestaurant(
                null, request(1), LAT, LNG
        );

        assertEquals(
                1020,
                quote.preparationSeconds()
        );
    }

    @Test
    void shouldRespectPreferredRestaurant() {

        MenuItem first = item(
                itemId, restaurantA,
                "pizza", "250.00", 600
        );

        MenuItem second = item(
                UUID.randomUUID(), restaurantB,
                "pizza", "100.00", 120
        );

        prepareItems(first);

        prepareCandidates(
                candidate(first, LAT, LNG, 0),
                candidate(second, LAT, LNG, 0)
        );

        var quote = service.selectRestaurant(
                restaurantA, request(1), LAT, LNG
        );

        assertEquals(
                restaurantA,
                quote.restaurantId()
        );
    }

    @Test
    void shouldRejectRestaurantOutsideDeliveryRadius() {

        MenuItem first = item(
                itemId, restaurantA,
                "pizza", "200.00", 120
        );

        prepareItems(first);

        prepareCandidates(
                candidate(
                        first,
                        LAT + 1.0,
                        LNG,
                        0
                )
        );

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.selectRestaurant(
                        null, request(1), LAT, LNG
                )
        );
    }

    @Test
    void shouldRejectRestaurantUnableToFulfillCompleteCart() {

        MenuItem pizza = item(
                itemId, restaurantA,
                "pizza", "200.00", 120
        );

        MenuItem burger = item(
                UUID.randomUUID(), restaurantB,
                "burger", "100.00", 60
        );

        when(repository.findByIds(
                Set.of(pizza.id(), burger.id())
        )).thenReturn(List.of(pizza, burger));

        when(repository.findRestaurantCandidates(
                Set.of("pizza", "burger")
        )).thenReturn(List.of(
                candidate(pizza, LAT, LNG, 0),
                candidate(burger, LAT, LNG, 0)
        ));

        var requested = List.of(
                new RestaurantSelectionService.RequestedItem(
                        pizza.id(), 1
                ),
                new RestaurantSelectionService.RequestedItem(
                        burger.id(), 1
                )
        );

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.selectRestaurant(
                        null, requested, LAT, LNG
                )
        );
    }

    @Test
    void shouldRejectMissingMenuItem() {

        when(repository.findByIds(Set.of(itemId)))
                .thenReturn(List.of());

        assertStatus(
                HttpStatus.NOT_FOUND,
                () -> service.selectRestaurant(
                        null, request(1), LAT, LNG
                )
        );
    }

    @Test
    void shouldRejectInvalidQuantity() {

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.selectRestaurant(
                        null, request(0), LAT, LNG
                )
        );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.selectRestaurant(
                        null, request(51), LAT, LNG
                )
        );

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectInvalidCoordinates() {

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.selectRestaurant(
                        null, request(1), 100, LNG
                )
        );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.selectRestaurant(
                        null, request(1), LAT, 190
                )
        );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.selectRestaurant(
                        null, request(1), Double.NaN, LNG
                )
        );

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectEmptyCart() {

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.selectRestaurant(
                        null, List.of(), LAT, LNG
                )
        );

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectCombinedDishQuantityAboveLimit() {

        MenuItem first = item(
                itemId, restaurantA,
                "pizza", "200.00", 120
        );

        prepareItems(first);

        var requested = List.of(
                new RestaurantSelectionService.RequestedItem(
                        itemId, 30
                ),
                new RestaurantSelectionService.RequestedItem(
                        itemId, 30
                )
        );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.selectRestaurant(
                        null, requested, LAT, LNG
                )
        );
    }

    private MenuItem item(
            UUID id,
            UUID restaurantId,
            String foodKey,
            String price,
            int preparationSeconds
    ) {

        return new MenuItem(
                id,
                restaurantId,
                foodKey,
                foodKey,
                "Test food",
                "Fast Food",
                new BigDecimal(price),
                preparationSeconds,
                true,
                true,
                null
        );
    }

    private MenuCatalogRepository.RestaurantCandidate candidate(
            MenuItem item,
            double lat,
            double lng,
            int activeOrders
    ) {

        return new MenuCatalogRepository.RestaurantCandidate(
                item,
                "Test Restaurant",
                lat,
                lng,
                60,
                true,
                activeOrders
        );
    }

    private void prepareItems(MenuItem item) {

        when(repository.findByIds(Set.of(item.id())))
                .thenReturn(List.of(item));
    }

    private void prepareCandidates(
            MenuCatalogRepository.RestaurantCandidate... items
    ) {

        when(repository.findRestaurantCandidates(
                Set.of("pizza")
        )).thenReturn(List.of(items));
    }

    private List<RestaurantSelectionService.RequestedItem>
    request(int quantity) {

        return List.of(
                new RestaurantSelectionService.RequestedItem(
                        itemId, quantity
                )
        );
    }

    private void assertStatus(
            HttpStatus status,
            org.junit.jupiter.api.function.Executable action
    ) {

        var exception = assertThrows(
                ResponseStatusException.class,
                action
        );

        assertEquals(
                status,
                exception.getStatusCode()
        );
    }
}