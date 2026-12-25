package Tomato_live.restaurant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;

import org.springframework.jdbc.core.namedparam
        .MapSqlParameterSource;

import org.springframework.jdbc.core.namedparam
        .NamedParameterJdbcTemplate;

import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CatalogQueryServiceCoverageTest {

    @Mock
    private NamedParameterJdbcTemplate jdbc;

    private CatalogQueryService service;

    @BeforeEach
    void setUp() {

        service = new CatalogQueryService(jdbc);
    }

    @Test
    void shouldSearchFoodUsingParameterizedQuery() {

        service.searchFood(
                "Pizza",
                null,
                null,
                null,
                20,
                0
        );

        var parameters = captureParameters();

        assertEquals(
                "%Pizza%",
                parameters.getValue("search")
        );

        assertEquals(
                20,
                parameters.getValue("limit")
        );

        assertEquals(
                0,
                parameters.getValue("offset")
        );
    }

    @Test
    void shouldTrimSearchAndCategoryFilters() {

        service.searchFood(
                "  Pizza  ",
                "  Fast Food  ",
                null,
                null,
                20,
                0
        );

        var parameters = captureParameters();

        assertEquals(
                "%Pizza%",
                parameters.getValue("search")
        );

        assertEquals(
                "Fast Food",
                parameters.getValue("category")
        );
    }

    @Test
    void shouldFilterByRestaurantAndVegetarianPreference() {

        UUID restaurantId = UUID.randomUUID();

        service.searchFood(
                null,
                null,
                restaurantId,
                true,
                20,
                0
        );

        var parameters = captureParameters();

        assertEquals(
                restaurantId,
                parameters.getValue("restaurantId")
        );

        assertEquals(
                true,
                parameters.getValue("vegetarian")
        );
    }

    @Test
    void shouldSupportNonVegetarianFilter() {

        service.searchFood(
                null,
                null,
                null,
                false,
                20,
                0
        );

        var parameters = captureParameters();

        assertEquals(
                false,
                parameters.getValue("vegetarian")
        );
    }

    @Test
    void shouldIgnoreBlankOptionalFilters() {

        service.searchFood(
                "   ",
                "   ",
                null,
                null,
                10,
                20
        );

        var parameters = captureParameters();

        assertFalse(parameters.hasValue("search"));

        assertFalse(parameters.hasValue("category"));

        assertFalse(parameters.hasValue("restaurantId"));

        assertFalse(parameters.hasValue("vegetarian"));

        assertEquals(
                20,
                parameters.getValue("offset")
        );
    }

    @Test
    void shouldKeepUserSearchOutsideSqlText() {

        String search = "' OR 1=1 --";

        service.searchFood(
                search,
                null,
                null,
                null,
                20,
                0
        );

        ArgumentCaptor<String> sql =
                ArgumentCaptor.forClass(String.class);

        ArgumentCaptor<MapSqlParameterSource> parameters =
                ArgumentCaptor.forClass(
                        MapSqlParameterSource.class
                );

        verify(jdbc).query(
                sql.capture(),
                parameters.capture(),
                ArgumentMatchers
                        .<RowMapper<CatalogQueryService.CatalogItem>>any()
        );

        assertFalse(sql.getValue().contains(search));

        assertTrue(
                sql.getValue().contains(":search")
        );

        assertEquals(
                "%" + search + "%",
                parameters.getValue().getValue("search")
        );
    }

    @Test
    void shouldRejectOversizedSearch() {

        var exception = assertThrows(
                ResponseStatusException.class,
                () -> service.searchFood(
                        "a".repeat(101),
                        null,
                        null,
                        null,
                        20,
                        0
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(jdbc);
    }

    @Test
    void shouldRejectInvalidPagination() {

        for (int limit : List.of(0, -1, 101)) {

            assertThrows(
                    ResponseStatusException.class,
                    () -> service.searchFood(
                            null,
                            null,
                            null,
                            null,
                            limit,
                            0
                    )
            );
        }

        assertThrows(
                ResponseStatusException.class,
                () -> service.searchFood(
                        null,
                        null,
                        null,
                        null,
                        20,
                        -1
                )
        );

        assertThrows(
                ResponseStatusException.class,
                () -> service.findRestaurants(
                        20,
                        10001
                )
        );

        verifyNoInteractions(jdbc);
    }

    @Test
    void shouldReturnRestaurantSummaries() {

        var restaurant =
                new CatalogQueryService.RestaurantSummary(
                        UUID.randomUUID(),
                        "Test Kitchen",
                        28.9845,
                        77.7064,
                        120,
                        true,
                        15L
                );

        when(jdbc.query(
                anyString(),
                any(MapSqlParameterSource.class),
                ArgumentMatchers
                        .<RowMapper<CatalogQueryService.RestaurantSummary>>any()
        )).thenReturn(List.of(restaurant));

        var result = service.findRestaurants(
                20,
                0
        );

        assertEquals(1, result.size());

        assertEquals(
                restaurant,
                result.getFirst()
        );
    }

    @Test
    void shouldReturnAvailableFoodCategories() {

        when(jdbc.query(
                anyString(),
                any(MapSqlParameterSource.class),
                ArgumentMatchers.<RowMapper<String>>any()
        )).thenReturn(
                List.of("Pizza", "Burger", "Dessert")
        );

        assertEquals(
                List.of("Pizza", "Burger", "Dessert"),
                service.findCategories()
        );
    }

    private MapSqlParameterSource captureParameters() {

        ArgumentCaptor<MapSqlParameterSource> captor =
                ArgumentCaptor.forClass(
                        MapSqlParameterSource.class
                );

        verify(jdbc).query(
                anyString(),
                captor.capture(),
                ArgumentMatchers
                        .<RowMapper<CatalogQueryService.CatalogItem>>any()
        );

        return captor.getValue();
    }
}