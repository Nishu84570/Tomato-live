package Tomato_live.restaurant;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface RestaurantProfileRepository
        extends JpaRepository<RestaurantProfile, UUID> {

    List<RestaurantProfile> findByAcceptingOrdersTrue();

    List<RestaurantProfile> findByAutoManagedTrue();

    List<RestaurantProfile>
    findByAcceptingOrdersTrueAndAutoManagedTrue();
}