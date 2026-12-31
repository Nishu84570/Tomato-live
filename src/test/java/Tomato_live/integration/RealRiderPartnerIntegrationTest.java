package Tomato_live.integration;

import Tomato_live.realworld.RealRiderPartnerService;
import Tomato_live.realworld.RealWorldAccessService;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RealRiderPartnerIntegrationTest
        extends IntegrationTestConfiguration {

    private RealRiderPartnerService service() {
        return new RealRiderPartnerService(
                jdbc, new RealWorldAccessService(jdbc));
    }

    private UUID verifiedCustomer() {

        UUID id = createCustomer();

        jdbc.update("""
                UPDATE users
                SET email_verified_at = clock_timestamp(),
                    real_world_enrolled_at = clock_timestamp()
                WHERE id = ?
                """, id);

        return id;
    }

    private Jwt token(UUID id, String world, String role) {

        Long version = jdbc.queryForObject(
                "SELECT auth_version FROM users WHERE id = ?",
                Long.class, id
        );

        return Jwt.withTokenValue("integration-test-token")
                .header("alg", "HS256")
                .subject(id.toString())
                .claim("world", world)
                .claim("role", role)
                .claim("av", version)
                .build();
    }

    private RealRiderPartnerService.ApplyRequest application() {
        return new RealRiderPartnerService.ApplyRequest(
                "Test Rider", "Meerut", "MOTORCYCLE");
    }

    private void expectStatus(HttpStatus expected, Runnable work) {

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class, work::run
        );

        assertEquals(expected, ex.getStatusCode());
    }

    @Test
    void approvedPartnerCanGoOnlineAndOffline() {

        transaction.executeWithoutResult(tx -> {
            var service = service();

            UUID user = verifiedCustomer();

            Jwt rider = token(user, "REAL", "CUSTOMER");
            Jwt admin = token(createUser("ADMIN"), "VIRTUAL", "ADMIN");

            var pending = service.apply(rider, application());

            assertEquals("PENDING", pending.status());
            assertFalse(pending.available());

            expectStatus(HttpStatus.FORBIDDEN, () ->
                    service.availability(rider,
                            new RealRiderPartnerService.AvailabilityRequest(true)));

            assertEquals(pending.id(),
                    service.apply(rider, application()).id());

            var approved = service.review(admin, pending.id(),
                    new RealRiderPartnerService.ReviewRequest("APPROVE", ""));

            assertEquals("APPROVED", approved.status());
            assertFalse(approved.available());

            assertTrue(service.availability(rider,
                    new RealRiderPartnerService.AvailabilityRequest(true))
                    .available());

            assertFalse(service.availability(rider,
                    new RealRiderPartnerService.AvailabilityRequest(false))
                    .available());

            assertEquals(0, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM rider_profiles WHERE user_id = ?
                    """, Integer.class, user));

            tx.setRollbackOnly();
        });
    }

    @Test
    void rejectsVirtualUnverifiedAndFakeAdminAccess() {

        transaction.executeWithoutResult(tx -> {
            var service = service();

            UUID user = verifiedCustomer();
            UUID unverified = createCustomer();

            expectStatus(HttpStatus.FORBIDDEN, () ->
                    service.apply(
                            token(user, "VIRTUAL", "CUSTOMER"),
                            application()));

            expectStatus(HttpStatus.FORBIDDEN, () ->
                    service.apply(
                            token(unverified, "REAL", "CUSTOMER"),
                            application()));

            Jwt rider = token(user, "REAL", "CUSTOMER");

            var pending = service.apply(rider, application());

            expectStatus(HttpStatus.FORBIDDEN, () ->
                    service.review(
                            token(user, "VIRTUAL", "ADMIN"),
                            pending.id(),
                            new RealRiderPartnerService.ReviewRequest(
                                    "APPROVE", "")));

            assertEquals("PENDING",
                    service.myApplications(rider).getFirst().status());

            tx.setRollbackOnly();
        });
    }

    @Test
    void rejectionAllowsNewApplicationWithoutDeletingHistory() {

        transaction.executeWithoutResult(tx -> {
            var service = service();

            Jwt rider = token(verifiedCustomer(), "REAL", "CUSTOMER");
            Jwt admin = token(createUser("ADMIN"), "VIRTUAL", "ADMIN");

            var first = service.apply(rider, application());

            var rejected = service.review(admin, first.id(),
                    new RealRiderPartnerService.ReviewRequest(
                            "REJECT", "Sandbox application incomplete"));

            assertEquals("REJECTED", rejected.status());

            var second = service.apply(rider, application());

            assertNotEquals(first.id(), second.id());
            assertEquals(2, service.myApplications(rider).size());

            tx.setRollbackOnly();
        });
    }

    @Test
    void expiredAvailabilityCannotBeUsedForDispatch() {

        transaction.executeWithoutResult(tx -> {
            var service = service();

            Jwt rider = token(verifiedCustomer(), "REAL", "CUSTOMER");
            Jwt admin = token(createUser("ADMIN"), "VIRTUAL", "ADMIN");

            var pending = service.apply(rider, application());

            service.review(admin, pending.id(),
                    new RealRiderPartnerService.ReviewRequest("APPROVE", ""));

            service.availability(rider,
                    new RealRiderPartnerService.AvailabilityRequest(true));

            jdbc.update("""
                    UPDATE real_delivery_partners
                    SET available_until = clock_timestamp()
                        - INTERVAL '1 minute'
                    WHERE id = ?
                    """, pending.id());

            assertFalse(service.myApplications(rider).getFirst().available());

            tx.setRollbackOnly();
        });
    }

    @Test
    void customerCannotSeeAnotherRidersApplication() {

        transaction.executeWithoutResult(tx -> {
            var service = service();

            Jwt first = token(verifiedCustomer(), "REAL", "CUSTOMER");
            Jwt second = token(verifiedCustomer(), "REAL", "CUSTOMER");

            service.apply(first, application());

            assertEquals(1, service.myApplications(first).size());
            assertTrue(service.myApplications(second).isEmpty());

            tx.setRollbackOnly();
        });
    }

    @Test
    void databaseRejectsDuplicateActiveApplication() {

        transaction.executeWithoutResult(tx -> {

            UUID user = verifiedCustomer();

            service().apply(
                    token(user, "REAL", "CUSTOMER"), application());

            assertThrows(DataIntegrityViolationException.class, () ->
                    jdbc.update("""
                            INSERT INTO real_delivery_partners
                            (id, applicant_id, name, city, vehicle_type)
                            VALUES (?, ?, 'Second Rider', 'Meerut', 'SCOOTER')
                            """, UUID.randomUUID(), user));

            tx.setRollbackOnly();
        });
    }
}