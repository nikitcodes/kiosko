package pe.kiosko.auth.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.auth.auth.AuthDtos.LoginRequest;
import pe.kiosko.auth.auth.AuthDtos.LoginResponse;
import pe.kiosko.auth.auth.AuthDtos.MeResponse;
import pe.kiosko.auth.auth.AuthDtos.RegisterRequest;
import pe.kiosko.auth.auth.AuthDtos.TokenResponse;
import pe.kiosko.auth.common.ApiException;
import pe.kiosko.auth.common.ClientInfo;
import pe.kiosko.auth.config.AuthProperties;
import pe.kiosko.auth.email.EmailVerificationService;
import pe.kiosko.auth.email.MailService;
import pe.kiosko.auth.mfa.MfaService;
import pe.kiosko.auth.password.PasswordPolicy;
import pe.kiosko.auth.token.RefreshTokenService;
import pe.kiosko.auth.token.TokenIssuer;
import pe.kiosko.auth.user.Role;
import pe.kiosko.auth.user.User;
import pe.kiosko.auth.user.UserRepository;

/**
 * LÓGICA PRINCIPAL DE AUTENTICACIÓN: registro, login, refresh, logout.
 *
 * Aquí se responde a "¿cómo se autentica?": contra NUESTRA base de datos (auth_db). No hay ningún
 * proveedor externo. Comparamos la contraseña enviada con el hash BCrypt guardado y, si coincide,
 * emitimos nuestros propios tokens firmados con nuestra llave privada.
 *
 * @Service = componente de lógica de negocio. @Transactional = todo el método corre en UNA
 * transacción de BD: si algo falla a la mitad, se deshace todo (rollback).
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final TokenIssuer tokenIssuer;
    private final RefreshTokenService refreshTokens;
    private final MfaService mfaService;
    private final EmailVerificationService emailVerification;
    private final MailService mail;
    private final AuthProperties properties;
    private final Clock clock;
    /** Hash falso para gastar el mismo tiempo cuando el correo no existe (ver login). */
    private final String dummyHash;

    /**
     * INYECCIÓN POR CONSTRUCTOR: Spring ve que el constructor pide estos objetos, los busca entre
     * sus beans y los pasa. No usamos "new UserRepository()": Spring arma el grafo de objetos.
     */
    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, PasswordPolicy passwordPolicy,
                       TokenIssuer tokenIssuer, RefreshTokenService refreshTokens, MfaService mfaService,
                       EmailVerificationService emailVerification, MailService mail,
                       AuthProperties properties, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.tokenIssuer = tokenIssuer;
        this.refreshTokens = refreshTokens;
        this.mfaService = mfaService;
        this.emailVerification = emailVerification;
        this.mail = mail;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("kiosko-dummy-password-para-igualar-tiempos");
    }

    // ================================================================================ REGISTRO

    /**
     * Registra un usuario. SIEMPRE responde igual (202) aunque el correo ya exista: si dijéramos
     * "ese correo ya está registrado", un atacante podría descubrir quién tiene cuenta
     * ("enumeración de usuarios"). En su lugar, al dueño real le llega un correo avisándole.
     */
    @Transactional
    public void register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        passwordPolicy.validate(request.password(), email);
        // Calculamos el hash ANTES de mirar si existe, para que ambos caminos tarden lo mismo.
        String passwordHash = passwordEncoder.encode(request.password());

        Optional<User> existing = users.findByEmail(email);
        if (existing.isPresent()) {
            mail.sendAlreadyRegistered(existing.get());
            return;
        }
        User user = new User(email, passwordHash, request.fullName().trim(), Role.CUSTOMER, Instant.now(clock));
        users.save(user);
        emailVerification.sendVerification(user);
        log.info("Usuario registrado {}", user.getId());
    }

    // =================================================================================== LOGIN

    /**
     * Paso 1 del login (correo + contraseña).
     *
     * noRollbackFor = ApiException.class → ¡clave para el bloqueo por intentos! Cuando la contraseña
     * es incorrecta incrementamos failed_login_attempts y LUEGO lanzamos la excepción. Sin esta opción,
     * la excepción haría rollback y el contador nunca subiría: el bloqueo no funcionaría jamás.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResponse login(LoginRequest request, ClientInfo client) {
        Instant now = Instant.now(clock);
        String email = normalizeEmail(request.email());
        User user = users.findByEmail(email).orElse(null);

        // BCrypt solo acepta hasta 72 bytes: una contraseña más larga nunca puede ser correcta.
        boolean fits = PasswordPolicy.fitsBcrypt(request.password());
        if (user == null) {
            // Defensa contra "timing attacks": comparar contra un hash falso tarda lo mismo que uno real,
            // así el atacante no distingue "correo inexistente" (rápido) de "contraseña mala" (lento).
            passwordEncoder.matches(fits ? request.password() : "", dummyHash);
            throw ApiException.invalidCredentials();
        }
        if (user.isLocked(now)) {
            // Ni siquiera comprobamos la contraseña: mientras dure el bloqueo, adivinar es inútil.
            throw ApiException.accountLocked();
        }
        if (!fits || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            boolean lockedNow = user.registerFailedLogin(properties.maxFailedLogins(), properties.lockoutDuration(), now);
            if (lockedNow) {
                log.warn("Cuenta {} bloqueada por intentos fallidos", user.getId());
                mail.sendAccountLocked(user);
            }
            throw ApiException.invalidCredentials();
        }
        if (!user.isEnabled()) {
            throw ApiException.accountDisabled();
        }

        // Si el hash usa un algoritmo/costo viejo, lo recalculamos ahora que tenemos la contraseña en claro.
        if (passwordEncoder.upgradeEncoding(user.getPasswordHash())) {
            user.rehashPassword(passwordEncoder.encode(request.password()), now);
        }

        if (user.isTotpEnabled()) {
            // La contraseña es correcta, pero falta el segundo factor. NO damos tokens todavía.
            // OJO: aquí NO reiniciamos failed_login_attempts. Si lo hiciéramos, un atacante que sabe la
            // contraseña podría probar 4 códigos, volver a hacer login (contador a 0) y repetir sin fin.
            // El contador se reinicia recién cuando el código 2FA también es correcto (MfaService).
            return LoginResponse.mfaRequired(mfaService.startChallenge(user));
        }
        user.registerSuccessfulLogin(now);
        return LoginResponse.withTokens(tokenIssuer.issueNewSession(user, List.of("pwd"), client));
        // Nota: no llamamos a users.save(user). La entidad viene de la BD dentro de esta transacción,
        // así que JPA detecta los cambios y hace el UPDATE solo al terminar ("dirty checking").
    }

    // ================================================================================= REFRESH

    /** También noRollbackFor: si rotate() detecta reuso, la revocación de la familia debe guardarse. */
    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse refresh(String refreshToken, ClientInfo client) {
        RefreshTokenService.Rotation rotation = refreshTokens.rotate(refreshToken, client);
        User user = users.findById(rotation.userId()).orElseThrow(ApiException::invalidToken);
        if (!user.isEnabled()) {
            refreshTokens.revokeAllForUser(user.getId());
            throw ApiException.accountDisabled();
        }
        return tokenIssuer.issueRotated(user, rotation);
    }

    // ================================================================================== LOGOUT

    public void logout(String refreshToken) {
        refreshTokens.revokeSession(refreshToken);
    }

    public void logoutAll(UUID userId) {
        refreshTokens.revokeAllForUser(userId);
    }

    // ====================================================================================== ME

    @Transactional(readOnly = true)
    public MeResponse me(UUID userId) {
        User user = users.findById(userId).orElseThrow(() -> ApiException.notFound("Usuario no encontrado"));
        return new MeResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole().name(),
                user.isEmailVerified(), user.isTotpEnabled(), user.getCreatedAt());
    }

    /** "  Ana@Mail.COM " y "ana@mail.com" deben ser la misma cuenta. */
    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
