package Tomato_live.simulation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IdleSimulationBatchTest {

    @Test
    void schedulerPreservesActiveProcessingAndFallback() {

        UUID idle = UUID.randomUUID();
        UUID active = UUID.randomUUID();

        SimulationProperties properties =
                new SimulationProperties();

        properties.setEnabled(true);
        properties.setIdleBatchEnabled(true);

        SimulatedRiderRepository repository =
                mock(SimulatedRiderRepository.class);

        AutonomousRiderService legacy =
                mock(AutonomousRiderService.class);

        IdleSimulationBatchService batch =
                mock(IdleSimulationBatchService.class);

        when(legacy.isIntegrationReady())
                .thenReturn(true);

        when(repository.findEnabledRiderIds(anyInt()))
                .thenReturn(List.of(idle, active));

        when(batch.processIdleTicks(List.of(idle, active)))
                .thenReturn(Set.of(idle));

        DeliverySimulationScheduler scheduler =
                new DeliverySimulationScheduler(
                        properties,
                        repository,
                        legacy,
                        batch
                );

        scheduler.runSimulation();

        verify(legacy).processTick(active);
        verify(legacy, never()).processTick(idle);

        clearInvocations(legacy);

        when(batch.processIdleTicks(List.of(idle, active)))
                .thenThrow(new IllegalStateException(
                        "Simulated batch failure"
                ));

        scheduler.runSimulation();

        verify(legacy).processTick(idle);
        verify(legacy).processTick(active);
    }

    @Test
    @EnabledIfEnvironmentVariable(
            named = "TOMATO_IDLE_BATCH_DB_TEST",
            matches = "true"
    )
    void postgresBatchRefreshesOnlyEligibleIdleRiders() {

        SingleConnectionDataSource ds =
                new SingleConnectionDataSource(
                        "jdbc:postgresql://127.0.0.1:5434/tomato_test",
                        "tomato_test_user",
                        "tomato_test_password",
                        true
                );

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

            Instant cutoff = Instant.now().minusSeconds(1);

            var result =
                    repository.refreshIdleRiders(ids, cutoff);

            assertEquals(1, result.size());
            assertEquals(ids.getFirst(),
                    result.getFirst().riderId());

            assertEquals(28.0, result.getFirst().lat());
            assertEquals(77.0, result.getFirst().lng());

            assertTrue(repository.refreshIdleRiders(
                    List.of(ids.getFirst()),
                    cutoff
            ).isEmpty());

        } finally {
            ds.destroy();
        }
    }
}