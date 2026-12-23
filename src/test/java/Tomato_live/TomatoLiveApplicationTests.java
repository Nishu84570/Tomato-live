package Tomato_live;

import org.junit.jupiter.api.Test;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.boot.test.context.SpringBootTest;

import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(
        named = "CONTEXT_TEST_ENABLED",
        matches = "true"
)
class TomatoLiveApplicationTests {

    @Test
    void contextLoads() {

        // Verifies that the complete Spring Boot
        // application context starts successfully.
    }
}