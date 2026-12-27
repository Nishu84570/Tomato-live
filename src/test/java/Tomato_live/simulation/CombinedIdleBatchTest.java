package Tomato_live.simulation;

import Tomato_live.kitchen.KitchenAutomationService;
import Tomato_live.kitchen.KitchenAutomationWorker;
import Tomato_live.kitchen.MultiRestaurantKitchenService;
import Tomato_live.kitchen.MultiRestaurantKitchenWorker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CombinedIdleBatchTest {

    private SingleConnectionDataSource testDataSource() {
        return new SingleConnectionDataSource(
                "jdbc:postgresql://127.0.0.1:5434/tomato_test",
                "tomato_test_user",
                "tomato_test_password",
                true
        );
    }

    @Test
    @EnabledIfEnvironmentVariable(
            named = "TOMATO_IDLE_BATCH_DB_TEST",
            matches = "true"
    )
    void combinedQueryPreservesEligibilityAndFallback() {

        SingleConnectionDataSource ds = testDataSource();

        try {
            JdbcTemplate jdbc = new JdbcTemplate(ds);

            jdbc.execute("""
                    CREATE TEMP TABLE users (
                        id uuid PRIMARY KEY,
                        enabled boolean,
                        role text,
                        email text
                    )
                    """);

            jdbc.execute("""
                    CREATE TEMP TABLE rider_profiles (
                        user_id uuid PRIMARY KEY
                    )
                    """);

            jdbc.execute("""
                    CREATE TEMP TABLE simulated_riders (
                        rider_id uuid PRIMARY KEY,
                        enabled boolean,
                        current_lat double precision,
                        current_lng double precision,
                        simulation_state text,
                        active_order_id uuid,
                        last_tick_at timestamptz,
                        updated_at timestamptz
                    )
                    """);

            jdbc.execute("""
                    CREATE TEMP TABLE orders (
                        rider_id uuid,
                        status text
                    )
                    """);

            jdbc.execute("""
                    CREATE TEMP TABLE rider_offers (
                        rider_id uuid,
                        status text,
                        expires_at timestamptz
                    )
                    """);

            jdbc.execute("""
                    CREATE TEMP TABLE simulation_pickup_waits (
                        rider_id uuid
                    )
                    """);

            List<UUID> ids = new ArrayList<>();

            for (int i = 0; i < 11; i++) {

                UUID id = UUID.randomUUID();
                ids.add(id);

                jdbc.update(
                        "INSERT INTO users VALUES (?, true, 'RIDER', ?)",
                        id,
                        "demo-rider-" + i + "@tomato.invalid"
                );

                jdbc.update(
                        "INSERT INTO rider_profiles VALUES (?)",
                        id
                );

                jdbc.update("""
                        INSERT INTO simulated_riders
                        VALUES (
                            ?, true, 28.0, 77.0, 'IDLE',
                            null,
                            clock_timestamp() - interval '10 seconds',
                            clock_timestamp()
                        )
                        """, id);
            }

            jdbc.update(
                    "INSERT INTO orders VALUES (?, 'READY')",
                    ids.get(1)
            );

            jdbc.update(
                    "INSERT INTO orders VALUES (?, 'PICKED_UP')",
                    ids.get(2)
            );

            jdbc.update("""
                    INSERT INTO rider_offers
                    VALUES (
                        ?, 'PENDING',
                        clock_timestamp() + interval '1 minute'
                    )
                    """, ids.get(3));

            jdbc.update(
                    "INSERT INTO simulation_pickup_waits VALUES (?)",
                    ids.get(4)
            );

            jdbc.update("""
                    UPDATE simulated_riders
                    SET simulation_state = 'MOVING_TO_CUSTOMER',
                        active_order_id = ?
                    WHERE rider_id = ?
                    """, UUID.randomUUID(), ids.get(5));

            jdbc.update(
                    "UPDATE users SET enabled=false WHERE id=?",
                    ids.get(6)
            );

            jdbc.update(
                    "UPDATE users SET email='normal@tomato.invalid' WHERE id=?",
                    ids.get(7)
            );

            Instant cutoff = Instant.now().minusSeconds(1);

            jdbc.update("""
                    UPDATE simulated_riders
                    SET last_tick_at=clock_timestamp()
                    WHERE rider_id=?
                    """, ids.get(8));

            jdbc.update(
                    "DELETE FROM rider_profiles WHERE user_id=?",
                    ids.get(9)
            );

            jdbc.update("""
                    UPDATE simulated_riders
                    SET enabled=false
                    WHERE rider_id=?
                    """, ids.get(10));

            SimulatedRiderRepository repository =
                    new SimulatedRiderRepository(jdbc);

            var result = repository.refreshIdleBatch(
                    100,
                    cutoff
            );

            assertEquals(
                    Set.of(
                            ids.get(0),
                            ids.get(1),
                            ids.get(2),
                            ids.get(3),
                            ids.get(4),
                            ids.get(5),
                            ids.get(8),
                            ids.get(9)
                    ),
                    new HashSet<>(result.riderIds())
            );

            assertEquals(1, result.heartbeats().size());

            assertEquals(
                    ids.getFirst(),
                    result.heartbeats().getFirst().riderId()
            );

            assertEquals(
                    28.0,
                    result.heartbeats().getFirst().lat()
            );

            assertEquals(
                    77.0,
                    result.heartbeats().getFirst().lng()
            );

            assertTrue(
                    repository.refreshIdleBatch(100, cutoff)
                            .heartbeats()
                            .isEmpty()
            );

            SimulationProperties properties =
                    new SimulationProperties();

            properties.setEnabled(true);
            properties.setIdleBatchEnabled(true);
            properties.setIdleSingleQueryEnabled(true);

            SimulatedRiderRepository mockedRepository =
                    mock(SimulatedRiderRepository.class);

            AutonomousRiderService legacy =
                    mock(AutonomousRiderService.class);

            IdleSimulationBatchService batch =
                    mock(IdleSimulationBatchService.class);

            when(legacy.isIntegrationReady())
                    .thenReturn(true);

            when(batch.processCombinedIdleTicks(anyInt()))
                    .thenReturn(result);

            DeliverySimulationScheduler scheduler =
                    new DeliverySimulationScheduler(
                            properties,
                            mockedRepository,
                            legacy,
                            batch
                    );

            scheduler.runSimulation();

            verify(mockedRepository, never())
                    .findEnabledRiderIds(anyInt());

            verify(legacy, never())
                    .processTick(ids.getFirst());

            verify(legacy)
                    .processTick(ids.get(1));

            clearInvocations(legacy);

            when(batch.processCombinedIdleTicks(anyInt()))
                    .thenThrow(new IllegalStateException(
                            "Simulated combined batch failure"
                    ));

            when(mockedRepository.findEnabledRiderIds(anyInt()))
                    .thenReturn(List.of(ids.get(0), ids.get(1)));

            when(batch.processIdleTicks(anyList()))
                    .thenReturn(Set.of(ids.get(0)));

            scheduler.runSimulation();

            verify(batch).processIdleTicks(
                    List.of(ids.get(0), ids.get(1))
            );

            verify(legacy).processTick(ids.get(1));

            verify(legacy, never()).processTick(ids.get(0));

        } finally {
            ds.destroy();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(
            named = "TOMATO_IDLE_BATCH_DB_TEST",
            matches = "true"
    )
    void kitchenPrefiltersDetectDueWork() {

        SingleConnectionDataSource ds = testDataSource();

        try {
            JdbcTemplate jdbc = new JdbcTemplate(ds);

            jdbc.execute("""
                    CREATE TEMP TABLE orders (
                        id uuid PRIMARY KEY,
                        status text,
                        payment_status text,
                        auto_managed boolean,
                        preparation_due_at timestamptz
                    )
                    """);

            jdbc.execute("""
                    CREATE TEMP TABLE order_pickup_stops (
                        order_id uuid,
                        auto_managed boolean,
                        ready_at timestamptz,
                        accepted_at timestamptz,
                        preparation_seconds integer
                    )
                    """);

            KitchenAutomationService single =
                    new KitchenAutomationService(
                            jdbc,
                            null
                    );

            MultiRestaurantKitchenService multi =
                    new MultiRestaurantKitchenService(
                            jdbc,
                            null,
                            null
                    );

            assertFalse(single.hasDueKitchenWork());
            assertFalse(multi.hasDueKitchenWork());

            UUID orderId = UUID.randomUUID();

            jdbc.update("""
                    INSERT INTO orders
                    VALUES (?, 'PLACED', 'SUCCEEDED', true, null)
                    """, orderId);

            assertTrue(single.hasDueKitchenWork());
            assertFalse(multi.hasDueKitchenWork());

            jdbc.update("""
                    UPDATE orders
                    SET status='ACCEPTED',
                        preparation_due_at=
                            clock_timestamp() + interval '1 minute'
                    WHERE id=?
                    """, orderId);

            assertFalse(single.hasDueKitchenWork());

            jdbc.update("""
                    UPDATE orders
                    SET preparation_due_at=
                        clock_timestamp() - interval '1 second'
                    WHERE id=?
                    """, orderId);

            assertTrue(single.hasDueKitchenWork());

            jdbc.update("""
                    INSERT INTO order_pickup_stops
                    VALUES (?, true, null, null, 30)
                    """, orderId);

            assertFalse(single.hasDueKitchenWork());
            assertTrue(multi.hasDueKitchenWork());

            jdbc.update("""
                    UPDATE order_pickup_stops
                    SET ready_at=clock_timestamp()
                    WHERE order_id=?
                    """, orderId);

            assertFalse(multi.hasDueKitchenWork());

        } finally {
            ds.destroy();
        }
    }

    @Test
    void kitchenWorkersPreserveOriginalProcessing() {

        KitchenAutomationService single =
                mock(KitchenAutomationService.class);

        KitchenAutomationWorker singleWorker =
                new KitchenAutomationWorker(single);

        when(single.hasDueKitchenWork())
                .thenReturn(false);

        singleWorker.processKitchenOrders();

        verify(single, never())
                .acceptPaidOrders(anyInt());

        verify(single, never())
                .completePreparedOrders(anyInt());

        when(single.hasDueKitchenWork())
                .thenReturn(true);

        singleWorker.processKitchenOrders();

        verify(single).acceptPaidOrders(anyInt());
        verify(single).completePreparedOrders(anyInt());

        MultiRestaurantKitchenService multi =
                mock(MultiRestaurantKitchenService.class);

        MultiRestaurantKitchenWorker multiWorker =
                new MultiRestaurantKitchenWorker(multi);

        when(multi.hasDueKitchenWork())
                .thenReturn(false);

        multiWorker.processKitchenOrders();

        verify(multi, never())
                .processAutomaticOrders(anyInt());

        when(multi.hasDueKitchenWork())
                .thenThrow(new IllegalStateException(
                        "Simulated prefilter failure"
                ));

        multiWorker.processKitchenOrders();

        verify(multi).processAutomaticOrders(anyInt());
    }
}