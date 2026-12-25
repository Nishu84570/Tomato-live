package Tomato_live.restaurant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CatalogCheckoutServiceCoverageTest {

    @Mock
    private RestaurantSelectionService selectionService;

    @Mock
    private JdbcTemplate jdbc;

    private CatalogCheckoutService service;

    private UUID orderId;
    private UUID restaurantId;
    private UUID itemId;

    private List<RestaurantSelectionService.RequestedItem>
            requestedItems;

    private static final double LAT = 28.9845;
    private static final double LNG = 77.7064;

    @BeforeEach
    void setUp() {

        service = new CatalogCheckoutService(
                selectionService,
                jdbc
        );

        orderId = UUID.randomUUID();
        restaurantId = UUID.randomUUID();
        itemId = UUID.randomUUID();

        requestedItems = List.of(
                new RestaurantSelectionService.RequestedItem(
                        itemId,
                        2
                )
        );
    }

    @Test
    void shouldCreateCheckoutQuote() {

        var expected = quote("300.00");

        when(selectionService.selectRestaurant(
                null,
                requestedItems,
                LAT,
                LNG
        )).thenReturn(expected);

        var result = service.createQuote(
                null,
                requestedItems,
                LAT,
                LNG
        );

        assertEquals(expected, result);
    }

    @Test
    void shouldConfirmValidQuote() {

        var expected = quote("300.00");

        prepareSelection(expected);

        var result = service.confirmQuote(
                restaurantId,
                requestedItems,
                LAT,
                LNG,
                money("300.00")
        );

        assertEquals(expected, result);
    }

    @Test
    void shouldRejectManipulatedCheckoutPrice() {

        prepareSelection(quote("300.00"));

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.confirmQuote(
                        restaurantId,
                        requestedItems,
                        LAT,
                        LNG,
                        money("1.00")
                )
        );
    }

    @Test
    void shouldRejectCheckoutWithoutRestaurant() {

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.confirmQuote(
                        null,
                        requestedItems,
                        LAT,
                        LNG,
                        money("300.00")
                )
        );

        verifyNoInteractions(selectionService);
    }

    @Test
    void shouldRejectInvalidExpectedTotal() {

        for (BigDecimal total : List.of(
                money("0.00"),
                money("-1.00")
        )) {

            assertStatus(
                    HttpStatus.BAD_REQUEST,
                    () -> service.confirmQuote(
                            restaurantId,
                            requestedItems,
                            LAT,
                            LNG,
                            total
                    )
            );
        }

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.confirmQuote(
                        restaurantId,
                        requestedItems,
                        LAT,
                        LNG,
                        null
                )
        );

        verifyNoInteractions(selectionService);
    }

    @Test
    void shouldRejectOrderTotalAboveSupportedLimit() {

        var excessive = quote("10000000000.00");

        prepareSelection(excessive);

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.confirmQuote(
                        restaurantId,
                        requestedItems,
                        LAT,
                        LNG,
                        excessive.total()
                )
        );
    }

    @Test
    void shouldBuildOrderDescription() {

        assertEquals(
                "2 x Pizza",
                service.buildOrderDescription(
                        quote("300.00")
                )
        );
    }

    @Test
    void shouldLimitOrderDescriptionLength() {

        var selected =
                new RestaurantSelectionService.SelectedItem(
                        itemId,
                        "pizza",
                        "P".repeat(600),
                        2,
                        money("150.00"),
                        money("300.00")
                );

        var quote =
                new RestaurantSelectionService.RestaurantQuote(
                        restaurantId,
                        "Test Restaurant",
                        LAT,
                        LNG,
                        true,
                        money("300.00"),
                        120,
                        1,
                        0,
                        300,
                        List.of(selected)
                );

        assertEquals(
                500,
                service.buildOrderDescription(quote).length()
        );
    }

    @Test
    void shouldPersistOrderItemSnapshotsAndPreparationPlan() {

        var quote = quote("300.00");

        prepareOrderRow(
                restaurantId,
                money("300.00"),
                "PLACED"
        );

        when(jdbc.update(
                contains("INSERT INTO order_items"),
                eq(orderId),
                eq(itemId),
                eq("pizza"),
                eq("Pizza"),
                eq(2),
                eq(money("150.00")),
                eq(money("300.00"))
        )).thenReturn(1);

        when(jdbc.update(
                contains("planned_preparation_seconds"),
                eq(120),
                eq(orderId)
        )).thenReturn(1);

        service.saveOrderSnapshots(orderId, quote);

        verify(jdbc).update(
                contains("INSERT INTO order_items"),
                eq(orderId),
                eq(itemId),
                eq("pizza"),
                eq("Pizza"),
                eq(2),
                eq(money("150.00")),
                eq(money("300.00"))
        );

        verify(jdbc).update(
                contains("planned_preparation_seconds"),
                eq(120),
                eq(orderId)
        );
    }

    @Test
    void shouldRejectSnapshotWithDifferentRestaurant() {

        prepareOrderRow(
                UUID.randomUUID(),
                money("300.00"),
                "PLACED"
        );

        assertThrows(
                IllegalStateException.class,
                () -> service.saveOrderSnapshots(
                        orderId,
                        quote("300.00")
                )
        );
    }

    @Test
    void shouldRejectSnapshotWithDifferentTotal() {

        prepareOrderRow(
                restaurantId,
                money("100.00"),
                "PLACED"
        );

        assertThrows(
                IllegalStateException.class,
                () -> service.saveOrderSnapshots(
                        orderId,
                        quote("300.00")
                )
        );
    }

    @Test
    void shouldRejectSnapshotForNonPlacedOrder() {

        prepareOrderRow(
                restaurantId,
                money("300.00"),
                "ACCEPTED"
        );

        assertThrows(
                IllegalStateException.class,
                () -> service.saveOrderSnapshots(
                        orderId,
                        quote("300.00")
                )
        );
    }

    private void prepareSelection(
            RestaurantSelectionService.RestaurantQuote quote
    ) {

        when(selectionService.selectRestaurant(
                restaurantId,
                requestedItems,
                LAT,
                LNG
        )).thenReturn(quote);
    }

    private void prepareOrderRow(
            UUID restaurant,
            BigDecimal total,
            String status
    ) {

        when(jdbc.queryForObject(
                anyString(),
                ArgumentMatchers.<RowMapper<Object[]>>any(),
                eq(orderId)
        )).thenReturn(
                new Object[]{restaurant, total, status}
        );
    }

    private RestaurantSelectionService.RestaurantQuote quote(
            String total
    ) {

        var selected =
                new RestaurantSelectionService.SelectedItem(
                        itemId,
                        "pizza",
                        "Pizza",
                        2,
                        money("150.00"),
                        money("300.00")
                );

        return new RestaurantSelectionService.RestaurantQuote(
                restaurantId,
                "Test Restaurant",
                LAT,
                LNG,
                true,
                money(total),
                120,
                1.0,
                0,
                300.0,
                List.of(selected)
        );
    }

    private BigDecimal money(String amount) {

        return new BigDecimal(amount);
    }

    private void assertStatus(
            HttpStatus status,
            org.junit.jupiter.api.function.Executable action
    ) {

        var exception = assertThrows(
                ResponseStatusException.class,
                action
        );

        assertEquals(status, exception.getStatusCode());
    }
}