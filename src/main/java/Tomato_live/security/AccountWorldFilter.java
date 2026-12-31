package Tomato_live.security;

import Tomato_live.user.AccountWorld;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

public final class AccountWorldFilter extends OncePerRequestFilter {

    public static AccountWorld resolve(Jwt jwt) {

        if (!jwt.getClaims().containsKey("world")) {
            return AccountWorld.VIRTUAL;
        }

        Object world = jwt.getClaims().get("world");

        if ("VIRTUAL".equals(world)) {
            return AccountWorld.VIRTUAL;
        }

        if ("REAL".equals(world)) {
            return AccountWorld.REAL;
        }

        return null;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain
    ) throws ServletException, IOException {

        String path = request.getRequestURI()
                .substring(request.getContextPath().length());

        boolean retiredEndpoint =
                path.equals("/api/real")
                || path.startsWith("/api/real/")
                || path.startsWith("/api/admin/real-partners")
                || path.startsWith("/api/admin/real-riders")
                || path.startsWith("/api/auth/world")
                || path.startsWith("/api/auth/switch-world")
                || path.equals("/api/auth/email")
                || path.startsWith("/api/auth/email/");

        if (retiredEndpoint) {
            deny(response);
            return;
        }

        var authentication = SecurityContextHolder
                .getContext()
                .getAuthentication();

        if (authentication instanceof JwtAuthenticationToken token
                && authentication.isAuthenticated()) {

            AccountWorld world = resolve(token.getToken());

            boolean recoveryEndpoint =
                    path.equals("/api/auth/login")
                    || path.equals("/api/auth/refresh")
                    || path.equals("/api/auth/logout");

            if (world != AccountWorld.VIRTUAL
                    && !(world == AccountWorld.REAL && recoveryEndpoint)) {
                deny(response);
                return;
            }
        }

        chain.doFilter(request, response);
    }

    private void deny(HttpServletResponse response) throws IOException {

        response.setStatus(403);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");

        response.getWriter().write("""
                {
                    "error": {
                        "code": "WORLD_ACCESS_DENIED",
                        "message": "This feature is unavailable"
                    }
                }
                """);
    }
}