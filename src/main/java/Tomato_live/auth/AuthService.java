package Tomato_live.auth;

import Tomato_live.auth.dto.AuthResponse;

import Tomato_live.email.EmailVerificationService;
import Tomato_live.email.TransactionalEmailService;
import Tomato_live.auth.dto.LoginRequest;
import Tomato_live.auth.dto.RegisterRequest;

import Tomato_live.notification.NotificationService;
import Tomato_live.notification.NotificationType;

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

    private final NotificationService notificationService;

    private final EmailVerificationService emailVerificationService;


    @org.springframework.beans.factory.annotation.Value(
            "${tomato.real-world.registration-enabled:false}"
    )
    private boolean realWorldRegistrationEnabled;

    @org.springframework.beans.factory.annotation.Value(
            "${tomato.email.enabled:false}"
    )
    private boolean externalEmailEnabled;

public AuthService(

            UserRepository userRepository,

            PasswordEncoder passwordEncoder,

            JwtService jwtService,

            NotificationService notificationService,

            EmailVerificationService emailVerificationService

    ) {

        this.userRepository = userRepository;

        this.passwordEncoder = passwordEncoder;

        this.jwtService = jwtService;

        this.notificationService = notificationService;

        this.emailVerificationService = emailVerificationService;
    }


    // ==========================================
    // REGISTER CUSTOMER
    // ==========================================

    @Transactional
    public AuthResponse register(RegisterRequest request) {

        if (request.world() == Tomato_live.user.AccountWorld.REAL) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Real World registration is disabled"
            );
        }


        String email =
                normalizeEmail(request.email());


        validateRegistrationEmail(email, request.world());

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

                passwordEncoder.encode(
                        request.password()
                )
        );

        user.setRole(Role.CUSTOMER);

        user.setAccountWorld(Tomato_live.user.AccountWorld.VIRTUAL);

        user.setEnabled(true);


        User savedUser;


        try {

            savedUser =
                    userRepository.saveAndFlush(user);

        } catch (DataIntegrityViolationException exception) {

            throw new ResponseStatusException(

                    HttpStatus.CONFLICT,

                    "Email already registered"
            );
        }


        AuthResponse response =
                buildAuthResponse(savedUser);


        // Welcome notification is created only
        // during successful account registration.

        notifyNewAccount(savedUser);

        emailVerificationService.enqueueRegistrationWelcome(
                savedUser.getId(),
                savedUser.getEmail(),
                savedUser.getName()
        );


        return response;
    }


    // ==========================================
    // LOGIN
    // ==========================================

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {

        String email =
                normalizeEmail(request.email());


        validatePasswordLength(
                request.password()
        );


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


        // Normal login must not generate
        // another welcome notification.

        return buildAuthResponse(user);
    }


    // ==========================================
    // ONE-TIME WELCOME NOTIFICATION
    // ==========================================

    private void notifyNewAccount(User user) {

        if (user.getRole() != Role.CUSTOMER) {

            return;
        }


        if (user.getEmail().endsWith(RESERVED_EMAIL_DOMAIN)) {

            return;
        }


        notificationService.createNotification(

                user.getId(),

                NotificationType.ACCOUNT_SIGNED_IN,

                "Welcome to Tomato!",

                "Welcome to Tomato app.",

                null,

                "ACCOUNT_CREATED:" + user.getId()
        );
    }


    // ==========================================
    // VALIDATE REGISTRATION EMAIL
    // ==========================================

    private void validateRegistrationEmail(
            String email,
            Tomato_live.user.AccountWorld world
    ) {

        if (world == Tomato_live.user.AccountWorld.REAL
                && emailVerificationService.isEnabled()
                && !TransactionalEmailService.isSupportedRecipient(email)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A valid personal email address is required"
            );
        }

        if (email.endsWith(RESERVED_EMAIL_DOMAIN)) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "This email domain is reserved"
            );
        }
    }


    // ==========================================
    // AUTHENTICATION RESPONSE
    // ==========================================

    private AuthResponse buildAuthResponse(User user) {

        String token =
                jwtService.generateToken(user);


        return new AuthResponse(

                user.getId(),

                user.getName(),

                user.getEmail(),

                user.getRole(),

                token,
                Tomato_live.user.AccountWorld.VIRTUAL
        );
    }


    // ==========================================
    // NORMALIZE EMAIL
    // ==========================================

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


    // ==========================================
    // PASSWORD VALIDATION
    // ==========================================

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
