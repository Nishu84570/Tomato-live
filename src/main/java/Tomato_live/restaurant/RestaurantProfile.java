package Tomato_live.restaurant;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = "restaurant_profiles")
@Getter
@Setter
@NoArgsConstructor
public class RestaurantProfile {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(nullable = false)
    private double lat;

    @Column(nullable = false)
    private double lng;

    @Column(
            name = "default_prep_seconds",
            nullable = false
    )
    private int defaultPrepSeconds = 600;

    @Column(
            name = "accepting_orders",
            nullable = false
    )
    private boolean acceptingOrders = true;

    @Column(
            name = "auto_managed",
            nullable = false
    )
    private boolean autoManaged = false;

    public RestaurantProfile(
            UUID userId,
            double lat,
            double lng,
            boolean autoManaged
    ) {

        this.userId = userId;
        this.lat = lat;
        this.lng = lng;
        this.autoManaged = autoManaged;
    }
}