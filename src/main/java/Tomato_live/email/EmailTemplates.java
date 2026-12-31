package Tomato_live.email;

import org.springframework.stereotype.Component;

@Component
public class EmailTemplates {

    @org.springframework.beans.factory.annotation.Autowired
    private EmailVerificationService verification;

    public EmailContent render(
            EmailOutboxRepository.EmailJob job
    ) {

        return switch (job.templateKey()) {

            case "WELCOME" -> welcome(job.recipientName());

            case "VERIFY_EMAIL" -> verificationEmail(job);
            case "PASSWORD_RESET" -> passwordResetEmail(job);
            case "PASSWORD_CHANGED" -> passwordChangedEmail(job);

            default -> throw new IllegalArgumentException(
                    "Unsupported email template"
            );
        };
    }

    private EmailContent welcome(String name) {

        String html = """
                <!DOCTYPE html>
                <html lang="en">
                <body style="margin:0;background:#f6f7fb;font-family:Arial,sans-serif;color:#202124;">

                <div style="max-width:560px;margin:32px auto;background:#fff;border-radius:18px;overflow:hidden;border:1px solid #e5e7eb;">

                    <div style="background:#b91c1c;padding:28px;color:#fff;">
                        <h1 style="margin:0;font-size:26px;">Tomato Live</h1>
                        <p style="margin:8px 0 0;">Fresh food. Smarter delivery.</p>
                    </div>

                    <div style="padding:30px;">
                        <h2 style="margin-top:0;color:#b91c1c;">
                            Welcome to Tomato Live!
                        </h2>

                        <p>Hello __NAME__,</p>

                        <p>
                            Thank you for joining the Tomato Live community.
                            Your account is ready.
                        </p>

                        <div style="background:#f0fdf4;border:1px solid #bbf7d0;border-radius:12px;padding:18px;margin:22px 0;">
                            <strong style="color:#15803d;">
                                Account successfully registered
                            </strong>
                        </div>

                        <p>
                            Discover restaurants, explore menus and follow
                            your orders with our live tracking experience.
                        </p>

                        <p>
                            Happy ordering!<br>
                            Team Tomato Live
                        </p>
                    </div>

                    <div style="padding:20px;background:#f9fafb;text-align:center;color:#6b7280;font-size:12px;">
                        This is an automated transactional email.
                    </div>

                </div>
                </body>
                </html>
                """;

        return new EmailContent(
                "Welcome to Tomato Live!",
                html.replace("__NAME__", escape(name))
        );
    }


    private EmailContent verificationEmail(
            EmailOutboxRepository.EmailJob job
    ) {

        String code = verification
                .getCodeForDelivery(
                        job.referenceId(),
                        job.recipientEmail()
                )
                .orElseThrow(() -> new IllegalArgumentException(
                        "Verification challenge is no longer active"
                ));

        String html = """
                <!DOCTYPE html>
                <html lang="en">
                <body style="background:#f6f7fb;font-family:Arial,sans-serif;color:#202124;margin:0;">
                    <div style="max-width:540px;background:#fff;border-radius:16px;margin:30px auto;overflow:hidden;border:1px solid #ddd;">

                        <div style="background:#b91c1c;padding:26px;color:#fff;">
                            <h1 style="margin:0;">Tomato Live</h1>
                            <p style="margin-bottom:0;">Secure account verification</p>
                        </div>

                        <div style="padding:28px;">
                            <h2>Verify your email address</h2>

                            <p>Hello __NAME__,</p>
                            <p>Enter this verification code inside Tomato Live to confirm your email address.</p>

                            <div style="padding:24px;background:#fff1f2;border:1px solid #fecdd3;border-radius:12px;text-align:center;margin:24px 0;">
                                <span style="font-size:36px;font-weight:bold;letter-spacing:6px;color:#b91c1c;">
                                    __CODE__
                                </span>
                            </div>

                            <p>This code expires within 10 minutes of being requested.</p>
                            <p>Never share this code with anyone.</p>
                            <p>If you did not request registration, ignore this email.</p>
                        </div>

                        <div style="background:#f9fafb;padding:18px;text-align:center;color:#6b7280;font-size:12px;">
                            Automated security notification - Tomato Live
                        </div>
                    </div>
                </body>
                </html>
                """;

        return new EmailContent(
                "Verify your Tomato Live account",
                html.replace("__NAME__", escape(job.recipientName()))
                    .replace("__CODE__", code)
        );
    }
    private static String escape(String value) {

        if (value == null) {
            return "Customer";
        }

        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    public record EmailContent(
            String subject,
            String html
    ) {
    }

    @org.springframework.beans.factory.annotation.Autowired
    private Tomato_live.email.PasswordResetService passwordResetService;

    private EmailContent passwordResetEmail(EmailOutboxRepository.EmailJob job) {

        var code = passwordResetService
                .getCodeForDelivery(
                        job.referenceId(),
                        job.recipientEmail()
                )
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "RESET_CHALLENGE_UNAVAILABLE"
                        )
                );

        String html = """
                <div style="font-family:Arial;max-width:540px;margin:auto;padding:32px;background:#ffffff">
                    <h1 style="color:#e23744">Tomato Live</h1>
                    <h2>Reset your password</h2>
                    <p>Use the following verification code to reset your password.</p>

                    <div style="background:#fff1f2;padding:24px;text-align:center;border-radius:12px;font-size:32px;letter-spacing:10px;font-weight:bold;color:#e23744">
                        %s
                    </div>

                    <p>This code expires in 10 minutes.</p>
                    <p>Never share this code with anyone.</p>
                    <p>If you did not request a password reset, ignore this email.</p>
                    <hr>
                    <p style="color:#777">Tomato Live Account Security</p>
                </div>
                """.formatted(code);

        return new EmailContent(
                "Reset your Tomato Live password",
                html
        );
    }

    private EmailContent passwordChangedEmail(EmailOutboxRepository.EmailJob job) {

        return new EmailContent(
                "Your Tomato Live password was changed",
                """
                <div style="font-family:Arial;max-width:540px;margin:auto;padding:32px">
                    <h1 style="color:#e23744">Tomato Live</h1>
                    <h2>Password changed successfully</h2>

                    <p>Your Tomato Live account password has been changed.</p>
                    <p>Your existing refresh sessions have been revoked.</p>

                    <p>If you did not make this change, reset your password immediately and secure your email account.</p>

                    <hr>
                    <p style="color:#777">Tomato Live Account Security</p>
                </div>
                """
        );
    }

}