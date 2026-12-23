package Tomato_live.rider;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RiderProfileRepository
        extends JpaRepository<RiderProfile, UUID> {

    // Blocking row lock for critical capacity changes.

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r

            FROM RiderProfile r

            WHERE r.userId = :userId
            """)
    Optional<RiderProfile> findByIdForUpdate(

            @Param("userId")
            UUID userId
    );


    // Non-blocking rider selection during dispatch.

    @Query(

            value = """
                    SELECT r.*

                    FROM rider_profiles r

                    WHERE r.user_id = :riderId

                    AND r.available = TRUE

                    AND r.occupied_slots < r.capacity

                    AND EXISTS (

                        SELECT 1

                        FROM users u

                        WHERE u.id = r.user_id

                        AND u.enabled = TRUE

                        AND u.role = 'RIDER'
                    )

                    FOR UPDATE OF r SKIP LOCKED
                    """,

            nativeQuery = true
    )
    Optional<RiderProfile>
    findAvailableByIdForUpdateSkipLocked(

            @Param("riderId")
            UUID riderId
    );


    @Query("""
            SELECT r

            FROM RiderProfile r

            WHERE r.available = true

            AND r.occupiedSlots < r.capacity
            """)
    List<RiderProfile> findAvailableRiders();


    long countByAvailableTrue();
}