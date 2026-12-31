package Tomato_live.ratelimit;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Component;

@Component
public class RateLimitPolicy {

    private final RateLimitProperties properties;

    public RateLimitPolicy(
            RateLimitProperties properties
    ) {
        this.properties = properties;
    }


    public Policy resolve(HttpServletRequest request) {

        String path = request.getServletPath();

        String method = request.getMethod();

        boolean post = "POST".equalsIgnoreCase(method);


        // Exclude non-API requests.

        if (!path.startsWith("/api/")) {
            return Policy.excluded();
        }


        // Exclude CORS preflight requests.

        if ("OPTIONS".equalsIgnoreCase(method)) {
            return Policy.excluded();
        }


        // Webhook and evaluation security are handled
        // by their dedicated mechanisms.

        if (path.equals("/api/payments/webhook")
                || path.equals("/api/eval/actors")) {

            return Policy.excluded();
        }


                // Password recovery fails closed if rate limiting is unavailable.

        if (post && path.startsWith("/api/auth/password-reset/")) {

            return new Policy(
                    "PASSWORD_RESET",
                    properties.getAuthLimit(),
                    true,
                    true
            );
        }

        // Authentication requests use IP-based limits.

        if (post && (
                path.equals("/api/auth/login")
                || path.equals("/api/auth/register")
        )) {

            return new Policy(
                    "AUTH",
                    properties.getAuthLimit(),
                    true,
                    true
            );
        }


        if (post && path.startsWith("/api/auth/email/")) {

            return new Policy(
                    "AUTH_EMAIL_VERIFICATION",
                    properties.getAuthLimit(),
                    true,
                    true
            );
        }

        if (post && path.equals("/api/orders")) {

            return new Policy(
                    "ORDER_CREATE",
                    properties.getOrderLimit(),
                    false,
                    false
            );
        }


        if (post && path.equals("/api/support/ask")) {

            String[] modes = request.getParameterValues("mode");

            if (modes != null
                    && modes.length == 1
                    && "history".equals(modes[0])) {

                return new Policy(
                        "AI_HISTORY",
                        Math.min(60, properties.getGeneralLimit()),
                        false,
                        true
                );
            }

            return new Policy(
                    "AI_SUPPORT",
                    properties.getAiLimit(),
                    false,
                    true
            );
        }


        if (post && path.equals("/api/rewards/quiz/start")) {

            return new Policy(
                    "AI_QUIZ",
                    properties.getQuizLimit(),
                    false,
                    true
            );
        }


        if (path.startsWith("/api/wallet")
                || path.startsWith("/api/rewards")
                || path.startsWith("/api/payments/wallet")) {

            return new Policy(
                    "WALLET_REWARDS",
                    properties.getWalletLimit(),
                    false,
                    false
            );
        }


        if (post && (
                path.equals("/api/riders/location")
                || path.matches("/api/riders/[^/]+/location")
        )) {

            return new Policy(
                    "RIDER_LOCATION",
                    properties.getRiderLocationLimit(),
                    false,
                    false
            );
        }


        return new Policy(
                "GENERAL",
                properties.getGeneralLimit(),
                false,
                false
        );
    }


    public record Policy(

            String bucket,

            int limit,

            boolean ipBased,

            boolean failClosed

    ) {

        public static Policy excluded() {

            return new Policy(
                    "EXCLUDED",
                    0,
                    false,
                    false
            );
        }

        public boolean isExcluded() {

            return "EXCLUDED".equals(bucket);
        }
    }
}