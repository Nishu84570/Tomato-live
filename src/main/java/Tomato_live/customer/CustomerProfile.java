package Tomato_live.customer;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = "customer_profiles")
@Getter
@Setter
@NoArgsConstructor
public class CustomerProfile {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "default_lat")
    private Double defaultLat;

    @Column(name = "default_lng")
    private Double defaultLng;

    public CustomerProfile(
            UUID userId,
            Double defaultLat,
            Double defaultLng
    ) {

        this.userId = userId;
        this.defaultLat = defaultLat;
        this.defaultLng = defaultLng;
    }
}