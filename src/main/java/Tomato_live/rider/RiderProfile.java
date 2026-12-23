package Tomato_live.rider;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = "rider_profiles")
@Getter
@Setter
@NoArgsConstructor
public class RiderProfile {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(nullable = false)
    private int capacity = 2;

    @Column(name = "occupied_slots", nullable = false)
    private int occupiedSlots = 0;

    @Column(nullable = false)
    private boolean available = true;

    public RiderProfile(UUID userId, int capacity) {

        if (capacity <= 0) {

            throw new IllegalArgumentException(
                    "Rider capacity must be positive"
            );
        }

        this.userId = userId;
        this.capacity = capacity;
    }

    public int getRemainingCapacity() {

        return capacity - occupiedSlots;
    }

    public boolean hasFreeCapacity() {

        return available && occupiedSlots < capacity;
    }

    public void reserveSlot() {

        if (!hasFreeCapacity()) {

            throw new IllegalStateException(
                    "No available rider capacity"
            );
        }

        occupiedSlots++;
    }

    public void releaseSlot() {

        if (occupiedSlots <= 0) {

            throw new IllegalStateException(
                    "No occupied slot to release"
            );
        }

        occupiedSlots--;
    }
}