package Tomato_live.admin;

import jakarta.validation.Valid;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.security.access.prepost.PreAuthorize;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.bind.annotation.*;

import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;


@RestController

@RequestMapping("/api/admin/management")

@PreAuthorize("hasRole('ADMIN')")

public class AdminMediaController {

    private final JdbcTemplate jdbc;

    private final AdminImageService imageService;

    private final AdminActorService actorService;


    public AdminMediaController(

            JdbcTemplate jdbc,

            AdminImageService imageService,

            AdminActorService actorService

    ) {

        this.jdbc = jdbc;

        this.imageService = imageService;

        this.actorService = actorService;
    }


    // ==========================================
    // GET MANAGEMENT IMAGES
    // ==========================================

    @GetMapping("/images/{type}")

    @Transactional(readOnly = true)

    public List<Map<String, Object>> getImages(

            @PathVariable String type

    ) {

        validateType(type);


        if ("food".equals(type)) {

            return jdbc.queryForList(

                    """
                    SELECT

                        m.id,

                        m.image_url

                    FROM menu_items m

                    JOIN users u

                        ON u.id = m.restaurant_id

                    WHERE u.role = 'RESTAURANT'

                      AND u.email LIKE
                          'demo-restaurant-%@tomato.invalid'

                    """
            );
        }


        String role = actorRole(type);


        return jdbc.queryForList(

                """
                SELECT

                    id,

                    profile_photo AS image_url

                FROM users

                WHERE role = ?

                  AND email LIKE ?

                """,

                role,

                emailPattern(type)
        );
    }


    // ==========================================
    // ADD RESTAURANT WITH OPTIONAL IMAGE
    // ==========================================

    @PostMapping("/restaurants/with-image")

    @ResponseStatus(HttpStatus.CREATED)

    @Transactional

    public Map<String, Object> createRestaurant(

            @Valid

            @RequestBody

            RestaurantWithImageRequest request

    ) {

        String photo =
                imageService.validateOptionalImage(
                        request.image()
                );


        var details = request.details();


        Map<String, Object> result =
                actorService.createRestaurant(

                        details.name(),

                        details.password(),

                        details.lat(),

                        details.lng(),

                        details.preparationSeconds()
                );


        UUID id = (UUID) result.get("id");


        updateActorImage(

                "restaurants",

                id,

                photo
        );


        return result;
    }


    // ==========================================
    // ADD RIDER WITH OPTIONAL IMAGE
    // ==========================================

    @PostMapping("/riders/with-image")

    @ResponseStatus(HttpStatus.CREATED)

    @Transactional

    public Map<String, Object> createRider(

            @Valid

            @RequestBody

            RiderWithImageRequest request

    ) {

        String photo =
                imageService.validateOptionalImage(
                        request.image()
                );


        var details = request.details();


        Map<String, Object> result =
                actorService.createRider(

                        details.name(),

                        details.password(),

                        details.lat(),

                        details.lng(),

                        details.speedKmh()
                );


        UUID id = (UUID) result.get("id");


        updateActorImage(

                "riders",

                id,

                photo
        );


        return result;
    }


    // ==========================================
    // UPDATE EXISTING IMAGE
    // ==========================================

    @PatchMapping("/images/{type}/{id}")

    @ResponseStatus(HttpStatus.NO_CONTENT)

    @Transactional

    public void updateImage(

            @PathVariable String type,

            @PathVariable UUID id,

            @Valid

            @RequestBody

            ImageUpdateRequest request

    ) {

        validateType(type);


        String image =
                imageService.validateOptionalImage(
                        request.image()
                );


        if ("food".equals(type)) {

            updateFoodImage(id, image);

        } else {

            updateActorImage(type, id, image);
        }
    }


    // ==========================================
    // UPDATE ACTOR PROFILE PHOTO
    // ==========================================

    private void updateActorImage(

            String type,

            UUID id,

            String photo

    ) {

        int updated = jdbc.update(

                """
                UPDATE users

                SET profile_photo = ?

                WHERE id = ?

                  AND role = ?

                  AND email LIKE ?

                """,

                photo,

                id,

                actorRole(type),

                emailPattern(type)
        );


        if (updated != 1) {

            throw new ResponseStatusException(

                    HttpStatus.NOT_FOUND,

                    "Managed actor not found"
            );
        }
    }


    // ==========================================
    // UPDATE FOOD IMAGE
    // ==========================================

    private void updateFoodImage(

            UUID id,

            String image

    ) {

        int updated = jdbc.update(

                """
                UPDATE menu_items m

                SET image_url = ?,

                    updated_at = CURRENT_TIMESTAMP

                WHERE m.id = ?

                  AND EXISTS (

                      SELECT 1

                      FROM users u

                      WHERE u.id = m.restaurant_id

                        AND u.role = 'RESTAURANT'

                        AND u.email LIKE
                            'demo-restaurant-%@tomato.invalid'
                  )

                """,

                image,

                id
        );


        if (updated != 1) {

            throw new ResponseStatusException(

                    HttpStatus.NOT_FOUND,

                    "Managed food item not found"
            );
        }
    }


    // ==========================================
    // VALIDATE MANAGEMENT TYPE
    // ==========================================

    private void validateType(String type) {

        if (
                !"restaurants".equals(type)

                && !"riders".equals(type)

                && !"food".equals(type)
        ) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Invalid management type"
            );
        }
    }


    private String actorRole(String type) {

        return switch (type) {

            case "restaurants" -> "RESTAURANT";

            case "riders" -> "RIDER";

            default -> throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Invalid actor type"
            );
        };
    }


    private String emailPattern(String type) {

        return switch (type) {

            case "restaurants" ->

                    "demo-restaurant-%@tomato.invalid";

            case "riders" ->

                    "demo-rider-%@tomato.invalid";

            default -> throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Invalid actor type"
            );
        };
    }


    // ==========================================
    // REQUEST RECORDS
    // ==========================================

    public record RestaurantWithImageRequest(

            @NotNull

            @Valid

            AdminManagementController.RestaurantRequest details,


            @Size(max = 180000)

            String image

    ) {
    }


    public record RiderWithImageRequest(

            @NotNull

            @Valid

            AdminManagementController.RiderRequest details,


            @Size(max = 180000)

            String image

    ) {
    }


    public record ImageUpdateRequest(

            @Size(max = 180000)

            String image

    ) {
    }
}