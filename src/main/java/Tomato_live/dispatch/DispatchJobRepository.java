package Tomato_live.dispatch;

import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface DispatchJobRepository
        extends JpaRepository<DispatchJob, UUID> {

    // Insert dispatch job without creating duplicates.
    @Modifying
    @Query(
            value = """
                    INSERT INTO dispatch_jobs (

                        order_id,

                        created_at,

                        next_attempt_at,

                        attempt_count

                    )

                    VALUES (

                        :orderId,

                        :now,

                        :now,

                        0

                    )

                    ON CONFLICT (order_id) DO NOTHING
                    """,

            nativeQuery = true
    )
    int insertIfAbsent(

            @Param("orderId")
            UUID orderId,

            @Param("now")
            Instant now
    );


    // Find dispatch jobs ready for processing.
    @Query("""
            SELECT j.orderId

            FROM DispatchJob j

            WHERE j.completedAt IS NULL

            AND j.nextAttemptAt <= :now

            ORDER BY j.nextAttemptAt ASC,
                     j.createdAt ASC
            """)
    List<UUID> findDueOrderIds(

            @Param("now")
            Instant now,

            Pageable pageable
    );


    // Pending queue size for admin monitoring.
    long countByCompletedAtIsNull();
}