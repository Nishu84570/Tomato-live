package Tomato_live.email;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class PasswordResetConfigurationTest {

    private final String secret =
            Base64.getEncoder().encodeToString(new byte[32]);

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withUserConfiguration(
                            EmailVerificationCode.class,
                            PasswordResetService.class
                    )
                    .withBean(JdbcTemplate.class,
                            () -> mock(JdbcTemplate.class))
                    .withBean(PasswordEncoder.class,
                            () -> mock(PasswordEncoder.class))
                    .withBean(TransactionalEmailService.class,
                            () -> mock(TransactionalEmailService.class))
                    .withBean(EmailDailyQuota.class,
                            () -> mock(EmailDailyQuota.class));

    @Test
    void passwordRecoveryWorksWithoutRegistrationVerification() {
        runner.withPropertyValues(
                "tomato.email.enabled=true",
                "tomato.email.verification-enabled=false",
                "tomato.email.password-reset-enabled=true",
                "tomato.email.verification-secret=" + secret
        ).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(PasswordResetService.class);
        });
    }

    @Test
    void passwordRecoveryRequiresEmailDelivery() {
        runner.withPropertyValues(
                "tomato.email.enabled=false",
                "tomato.email.verification-enabled=false",
                "tomato.email.password-reset-enabled=true",
                "tomato.email.verification-secret=" + secret
        ).run(context -> assertThat(context).hasFailed());
    }

    @Test
    void passwordRecoveryRequiresSecureSecret() {
        runner.withPropertyValues(
                "tomato.email.enabled=true",
                "tomato.email.verification-enabled=false",
                "tomato.email.password-reset-enabled=true",
                "tomato.email.verification-secret="
        ).run(context -> assertThat(context).hasFailed());
    }

    @Test
    void disabledEmailFeaturesDoNotPreventStartup() {
        runner.withPropertyValues(
                "tomato.email.enabled=false",
                "tomato.email.verification-enabled=false",
                "tomato.email.password-reset-enabled=false"
        ).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(PasswordResetService.class);
        });
    }
}
