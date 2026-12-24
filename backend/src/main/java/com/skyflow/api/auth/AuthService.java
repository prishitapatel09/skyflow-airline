package com.skyflow.api.auth;

import com.skyflow.api.common.BadRequestException;
import com.skyflow.api.common.ConflictException;
import com.skyflow.api.common.TooManyRequestsException;
import com.skyflow.api.common.UnauthorizedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;

/**
 * Sign up, log in, "who am I?".
 *
 * Passwords are hashed with BCrypt: a random salt + a deliberately SLOW hash
 * (~0.1 s). Slow is the point: a login waits 0.1 s once, but an attacker
 * with a leaked database must pay 0.1 s for EVERY guess, for EVERY user
 * (the salt means each user needs separate guessing).
 */
@Service
public class AuthService {

    /** Same message for "no such email" and "wrong password", so nobody can find out who has an account. */
    static final String WRONG_LOGIN = "Email or password is incorrect";
    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginThrottle throttle;
    private final Clock clock;
    // A real hash of a made-up password, to check against when the email doesn't exist (see login)
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService,
                       LoginThrottle throttle, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.throttle = throttle;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("not-a-real-password-just-for-timing");
    }

    /** A logged-in user plus their new key card (the controller puts it in a cookie). */
    public record LoggedIn(UserResponse user, String token) {
    }

    @Transactional
    public LoggedIn register(RegisterRequest request) {
        String email = normalize(request.email());
        if (tooLongForBcrypt(request.password())) {
            throw new BadRequestException("Password is too long");
        }
        if (users.existsByEmail(email)) {
            throw new ConflictException("An account with this email already exists");
        }

        String hash = passwordEncoder.encode(request.password());
        User user = new User(email, hash, request.name().trim(), clock.instant());
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // Two sign-ups with the same email at the same moment: the UNIQUE rule in the database catches the second
            throw new ConflictException("An account with this email already exists");
        }
        return new LoggedIn(UserResponse.from(user), jwtService.issue(user));
    }

    @Transactional(readOnly = true)
    public LoggedIn login(LoginRequest request) {
        String email = normalize(request.email());

        Optional<Duration> locked = throttle.lockedFor(email);
        if (locked.isPresent()) {
            long minutes = Math.max(1, (locked.get().toSeconds() + 59) / 60);
            throw new TooManyRequestsException(
                    "Too many failed logins. Try again in " + minutes + " minute(s).", locked.get());
        }

        Optional<User> user = users.findByEmail(email);
        // Always run BCrypt once, even for an unknown email. Otherwise "unknown email" would
        // answer instantly and "wrong password" would take 0.1 s, and the timing would leak who has an account.
        String hash = user.map(User::getPasswordHash).orElse(dummyHash);
        boolean passwordOk = !tooLongForBcrypt(request.password())
                && passwordEncoder.matches(request.password(), hash);

        if (user.isEmpty() || !passwordOk) {
            throttle.recordFailure(email);
            throw new UnauthorizedException(WRONG_LOGIN);
        }
        throttle.recordSuccess(email);
        return new LoggedIn(UserResponse.from(user.get()), jwtService.issue(user.get()));
    }

    @Transactional(readOnly = true)
    public UserResponse me(AuthUser authUser) {
        // The key card is valid, but the account could have been deleted since it was made
        return users.findById(authUser.id())
                .map(UserResponse::from)
                .orElseThrow(() -> new UnauthorizedException("Please log in again"));
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean tooLongForBcrypt(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES;
    }
}
