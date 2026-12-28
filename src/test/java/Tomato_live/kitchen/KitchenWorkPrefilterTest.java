package Tomato_live.kitchen;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.ResultSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class KitchenWorkPrefilterTest {

    @Test
    void sequentialCallsDoNotReuseStaleResults() {

        JdbcTemplate jdbc = mock(JdbcTemplate.class);

        when(jdbc.queryForObject(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any()
        )).thenAnswer(invocation -> {

            RowMapper<?> mapper = invocation.getArgument(1);

            ResultSet rs = mock(ResultSet.class);

            when(rs.getBoolean("single_due")).thenReturn(true);
            when(rs.getBoolean("multi_due")).thenReturn(false);

            return mapper.mapRow(rs, 0);
        });

        KitchenWorkPrefilter service =
                new KitchenWorkPrefilter(jdbc);

        assertTrue(service.hasSingleRestaurantWork());
        assertFalse(service.hasMultiRestaurantWork());

        verify(jdbc, times(2)).queryForObject(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any()
        );
    }

    @Test
    void concurrentWorkersShareOneDatabaseQuery()
            throws Exception {

        JdbcTemplate jdbc = mock(JdbcTemplate.class);

        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        when(jdbc.queryForObject(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any()
        )).thenAnswer(invocation -> {

            entered.countDown();

            assertTrue(release.await(5, TimeUnit.SECONDS));

            RowMapper<?> mapper = invocation.getArgument(1);

            ResultSet rs = mock(ResultSet.class);

            when(rs.getBoolean("single_due")).thenReturn(true);
            when(rs.getBoolean("multi_due")).thenReturn(false);

            return mapper.mapRow(rs, 0);
        });

        KitchenWorkPrefilter service =
                new KitchenWorkPrefilter(jdbc);

        FutureTask<Boolean> first = new FutureTask<>(
                service::hasSingleRestaurantWork
        );

        FutureTask<Boolean> second = new FutureTask<>(
                service::hasMultiRestaurantWork
        );

        Thread firstThread = new Thread(first);
        Thread secondThread = new Thread(second);

        firstThread.setDaemon(true);
        secondThread.setDaemon(true);

        try {

            firstThread.start();

            assertTrue(entered.await(5, TimeUnit.SECONDS));

            secondThread.start();

            long deadline = System.nanoTime()
                    + TimeUnit.SECONDS.toNanos(2);

            while (secondThread.getState() != Thread.State.WAITING
                    && System.nanoTime() < deadline) {

                Thread.sleep(1);
            }

            assertEquals(
                    Thread.State.WAITING,
                    secondThread.getState()
            );

        } finally {
            release.countDown();
        }

        assertTrue(first.get(5, TimeUnit.SECONDS));
        assertFalse(second.get(5, TimeUnit.SECONDS));

        verify(jdbc, times(1)).queryForObject(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any()
        );
    }

    @Test
    void failedQueryDoesNotPoisonFutureQueries() {

        JdbcTemplate jdbc = mock(JdbcTemplate.class);

        when(jdbc.queryForObject(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any()
        ))
                .thenThrow(new IllegalStateException("Database error"))
                .thenAnswer(invocation -> {

                    RowMapper<?> mapper = invocation.getArgument(1);

                    ResultSet rs = mock(ResultSet.class);

                    when(rs.getBoolean("single_due")).thenReturn(true);

                    return mapper.mapRow(rs, 0);
                });

        KitchenWorkPrefilter service =
                new KitchenWorkPrefilter(jdbc);

        assertThrows(
                IllegalStateException.class,
                service::hasSingleRestaurantWork
        );

        assertTrue(service.hasSingleRestaurantWork());
    }

    @Test
    void singleRestaurantFallsBackOnSharedFailure() {

        KitchenAutomationService kitchen =
                mock(KitchenAutomationService.class);

        KitchenWorkPrefilter shared =
                mock(KitchenWorkPrefilter.class);

        KitchenAutomationWorker worker =
                new KitchenAutomationWorker(kitchen);

        ReflectionTestUtils.setField(
                worker, "sharedPrefilter", shared
        );

        ReflectionTestUtils.setField(
                worker, "sharedPrefilterEnabled", true
        );

        when(shared.hasSingleRestaurantWork())
                .thenThrow(new IllegalStateException("Shared failure"));

        when(kitchen.hasDueKitchenWork()).thenReturn(true);

        worker.processKitchenOrders();
        worker.processKitchenOrders();

        verify(shared, times(1)).hasSingleRestaurantWork();
        verify(kitchen, times(2)).hasDueKitchenWork();
        verify(kitchen, times(2)).acceptPaidOrders(50);
        verify(kitchen, times(2)).completePreparedOrders(50);
    }

    @Test
    void multiRestaurantFallsBackOnSharedFailure() {

        MultiRestaurantKitchenService kitchen =
                mock(MultiRestaurantKitchenService.class);

        KitchenWorkPrefilter shared =
                mock(KitchenWorkPrefilter.class);

        MultiRestaurantKitchenWorker worker =
                new MultiRestaurantKitchenWorker(kitchen);

        ReflectionTestUtils.setField(
                worker, "sharedPrefilter", shared
        );

        ReflectionTestUtils.setField(
                worker, "sharedPrefilterEnabled", true
        );

        when(shared.hasMultiRestaurantWork())
                .thenThrow(new IllegalStateException("Shared failure"));

        when(kitchen.hasDueKitchenWork()).thenReturn(true);

        worker.processKitchenOrders();
        worker.processKitchenOrders();

        verify(shared, times(1)).hasMultiRestaurantWork();
        verify(kitchen, times(2)).hasDueKitchenWork();
        verify(kitchen, times(2)).processAutomaticOrders(50);
    }

    @Test
    void idleWorkerSkipsUnnecessaryProcessing() {

        KitchenAutomationService kitchen =
                mock(KitchenAutomationService.class);

        KitchenWorkPrefilter shared =
                mock(KitchenWorkPrefilter.class);

        KitchenAutomationWorker worker =
                new KitchenAutomationWorker(kitchen);

        ReflectionTestUtils.setField(
                worker, "sharedPrefilter", shared
        );

        ReflectionTestUtils.setField(
                worker, "sharedPrefilterEnabled", true
        );

        when(shared.hasSingleRestaurantWork()).thenReturn(false);

        worker.processKitchenOrders();

        verify(shared).hasSingleRestaurantWork();
        verifyNoInteractions(kitchen);
    }
}