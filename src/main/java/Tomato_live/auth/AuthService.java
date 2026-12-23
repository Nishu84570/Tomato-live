package Tomato_live.auth;

import Tomato_live.auth.dto.AuthResponse;
import Tomato_live.auth.dto.LoginRequest;
import Tomato_live.auth.dto.RegisterRequest;

import Tomato_live.security.JwtService;

import Tomato_live.user.Role;
import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class AuthService {

    private static final String RESERVED_EMAIL_DOMAIN =
            "@tomato.invalid";

    private final UserRepository userRepository;

    private final PasswordEncoder passwordEncoder;

    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    // Register a normal customer.

    @Transactional
    public AuthResponse register(RegisterRequest request) {

        String email = normalizeEmail(request.email());

        validateRegistrationEmail(email);

        validatePasswordLength(request.password());

        if (userRepository.existsByEmail(email)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Email already registered"
            );
        }

        User user = new User();

        user.setName(
                request.name().strip()
        );

        user.setEmail(email);

        user.setPassword(
                passwordEncoder.encode(request.password())
        );

        // Public registration never accepts a privileged role.

        user.setRole(Role.CUSTOMER);

        user.setEnabled(true);

        try {

            User savedUser =
                    userRepository.saveAndFlush(user);

            return buildAuthResponse(savedUser);

        } catch (DataIntegrityViolationException exception) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Email already registered"
            );
        }
    }

    // Login

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {

        String email = normalizeEmail(request.email());

        validatePasswordLength(request.password());

        User user = userRepository.findByEmail(email)

                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "Invalid email or password"
                        )
                );

        if (!passwordEncoder.matches(
                request.password(),
                user.getPassword()
        )) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid email or password"
            );
        }

        if (!user.isEnabled()) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Account is disabled"
            );
        }

        return buildAuthResponse(user);
    }

    // Prevent ordinary registrations from using internal
    // simulation and evaluation account namespaces.

    private void validateRegistrationEmail(String email) {

        if (email.endsWith(RESERVED_EMAIL_DOMAIN)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "This email domain is reserved"
            );
        }
    }

    // Generate signed JWT and authentication response.

    private AuthResponse buildAuthResponse(User user) {

        String token = jwtService.generateToken(user);

        return new AuthResponse(

                user.getId(),

                user.getName(),

                user.getEmail(),

                user.getRole(),

                token
        );
    }

    private String normalizeEmail(String email) {

        if (email == null || email.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Email is required"
            );
        }

        return email.strip()
                .toLowerCase(Locale.ROOT);
    }

    // BCrypt has a maximum password input size of 72 bytes.

    private void validatePasswordLength(String password) {

        if (password == null || password.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password is required"
            );
        }

        if (password.getBytes(
                StandardCharsets.UTF_8
        ).length > 72) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password must not exceed 72 bytes"
            );
        }
    }
}