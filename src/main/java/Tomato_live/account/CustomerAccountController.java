package Tomato_live.account;

import Tomato_live.order.OrderAuthorizationService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import java.time.LocalDate;
import java.time.ZoneId;

import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/wallet/account")
public class CustomerAccountController {

    private static final ZoneId INDIA_ZONE =
            ZoneId.of("Asia/Kolkata");

    private static final String JPEG_PREFIX =
            "data:image/jpeg;base64,";

    private static final int MAX_PHOTO_BYTES =
            128 * 1024;

    private static final int MAX_IMAGE_DIMENSION =
            512;

    private final JdbcTemplate jdbcTemplate;

    private final OrderAuthorizationService
            authorizationService;

    public CustomerAccountController(
            JdbcTemplate jdbcTemplate,
            OrderAuthorizationService authorizationService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.authorizationService = authorizationService;
    }


    // ==========================================
    // GET CUSTOMER ACCOUNT
    // ==========================================

    @GetMapping
    @Transactional(readOnly = true)
    public AccountResponse getAccount(
            @AuthenticationPrincipal Jwt jwt
    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        return loadAccount(customerId);
    }


    // ==========================================
    // UPDATE CUSTOMER PROFILE
    // ==========================================

    @PutMapping("/profile")
    @Transactional
    public AccountResponse updateProfile(

            @AuthenticationPrincipal Jwt jwt,

            @Valid
            @RequestBody ProfileUpdateRequest request

    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        String name = request.name().strip();

        if (
                name.isBlank()
                || name.length() > 100
                || name.codePoints().anyMatch(
                        Character::isISOControl
                )
        ) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please enter a valid profile name."
            );
        }

        String photo =
                validatePhoto(request.profilePhoto());

        int updated = jdbcTemplate.update(

                """
                UPDATE users
                SET name = ?,
                    profile_photo = ?
                WHERE id = ?
                  AND role = 'CUSTOMER'
                  AND enabled = TRUE
                """,

                name,
                photo,
                customerId
        );

        if (updated != 1) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Customer account is unavailable."
            );
        }

        return loadAccount(customerId);
    }


    // ==========================================
    // ACCOUNT INFORMATION AND KPI DATA
    // ==========================================

    private AccountResponse loadAccount(
            UUID customerId
    ) {

        LocalDate today =
                LocalDate.now(INDIA_ZONE);

        List<AccountResponse> results =
                jdbcTemplate.query(

                        """
                        SELECT
                            u.id,
                            u.name,
                            u.email,
                            u.profile_photo,

                            (
                                SELECT COUNT(*)
                                FROM orders o
                                WHERE o.customer_id = u.id
                            ) AS total_orders,

                            (
                                SELECT COUNT(*)
                                FROM quiz_attempts q
                                WHERE q.customer_id = u.id
                                  AND q.reward_day = ?
                                  AND q.status = 'SUBMITTED'
                            ) AS completed_challenges

                        FROM users u

                        WHERE u.id = ?
                          AND u.role = 'CUSTOMER'
                          AND u.enabled = TRUE
                        """,

                        (rs, rowNum) ->
                                new AccountResponse(

                                        rs.getObject(
                                                "id",
                                                UUID.class
                                        ),

                                        rs.getString("name"),

                                        rs.getString("email"),

                                        rs.getString(
                                                "profile_photo"
                                        ),

                                        rs.getLong(
                                                "total_orders"
                                        ),

                                        rs.getLong(
                                                "completed_challenges"
                                        )
                                ),

                        today,

                        customerId
                );

        if (results.isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Customer account is unavailable."
            );
        }

        return results.get(0);
    }


    // ==========================================
    // PROFILE PHOTO VALIDATION
    // ==========================================

    private String validatePhoto(String photo) {

        if (photo == null || photo.isBlank()) {
            return null;
        }

        if (!photo.startsWith(JPEG_PREFIX)) {
            throw invalidPhoto();
        }

        byte[] decoded;

        try {

            decoded = Base64.getDecoder().decode(
                    photo.substring(JPEG_PREFIX.length())
            );

        } catch (IllegalArgumentException exception) {

            throw invalidPhoto();
        }

        if (
                decoded.length == 0
                || decoded.length > MAX_PHOTO_BYTES
        ) {
            throw invalidPhoto();
        }

        try (
                ByteArrayInputStream input =
                        new ByteArrayInputStream(decoded);

                ImageInputStream imageInput =
                        ImageIO.createImageInputStream(input);

                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()
        ) {

            if (imageInput == null) {
                throw invalidPhoto();
            }

            Iterator<ImageReader> readers =
                    ImageIO.getImageReaders(imageInput);

            if (!readers.hasNext()) {
                throw invalidPhoto();
            }

            ImageReader reader = readers.next();

            try {

                reader.setInput(
                        imageInput,
                        true,
                        true
                );

                String format = reader.getFormatName();

                if (
                        !"JPEG".equalsIgnoreCase(format)
                        && !"JPG".equalsIgnoreCase(format)
                ) {
                    throw invalidPhoto();
                }

                int width = reader.getWidth(0);

                int height = reader.getHeight(0);

                if (
                        width < 1
                        || height < 1
                        || width > MAX_IMAGE_DIMENSION
                        || height > MAX_IMAGE_DIMENSION
                ) {
                    throw invalidPhoto();
                }

                BufferedImage image = reader.read(0);

                if (image == null) {
                    throw invalidPhoto();
                }

                // Re-encode the image to avoid preserving
                // unnecessary metadata.

                boolean encoded = ImageIO.write(
                        image,
                        "jpg",
                        output
                );

                if (
                        !encoded
                        || output.size() > MAX_PHOTO_BYTES
                ) {
                    throw invalidPhoto();
                }

                return JPEG_PREFIX
                        + Base64.getEncoder()
                                .encodeToString(
                                        output.toByteArray()
                                );

            } finally {

                reader.dispose();
            }

        } catch (IOException exception) {

            throw invalidPhoto();
        }
    }


    private ResponseStatusException invalidPhoto() {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Invalid or oversized profile photo."
        );
    }


    // ==========================================
    // REQUEST AND RESPONSE RECORDS
    // ==========================================

    public record ProfileUpdateRequest(

            @NotBlank
            @Size(max = 100)
            String name,

            @Size(max = 180000)
            String profilePhoto

    ) {
    }


    public record AccountResponse(

            UUID id,

            String name,

            String email,

            String profilePhoto,

            long totalOrders,

            long completedChallenges

    ) {
    }
}