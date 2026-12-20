package pe.kiosko.auth.mfa;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.UUID;
import org.apache.commons.codec.binary.Base32;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.auth.auth.AuthDtos.TokenResponse;
import pe.kiosko.auth.common.ApiException;
import pe.kiosko.auth.common.ClientInfo;
import pe.kiosko.auth.common.SecureTokens;
import pe.kiosko.auth.config.AuthProperties;
import pe.kiosko.auth.email.MailService;
import pe.kiosko.auth.mfa.MfaDtos.RecoveryCodesResponse;
import pe.kiosko.auth.mfa.MfaDtos.TotpSetupResponse;
import pe.kiosko.auth.password.PasswordPolicy;
import pe.kiosko.auth.token.TokenIssuer;
import pe.kiosko.auth.user.User;
import pe.kiosko.auth.user.UserRepository;

/**
 * VERIFICACIÓN EN DOS PASOS (2FA con TOTP).
 *
 * Activación (usuario logueado):
 *   1. POST /2fa/setup  → generamos un secreto, lo guardamos CIFRADO, devolvemos el secreto/URI.
 *   2. El usuario lo agrega a Google Authenticator.
 *   3. POST /2fa/enable {password, code} → si la contraseña y el código son correctos, el 2FA queda
 *      ACTIVO y devolvemos 8 códigos de recuperación (solo esta vez).
 *   El paso 3 existe para comprobar que el usuario configuró bien la app ANTES de exigírsela.
 *   Pide la contraseña ("step-up"): con un access token robado, un atacante podría activar SU
 *   propia app en tu cuenta y dejarte afuera. La contraseña prueba que eres tú, ahora.
 *
 * Login con 2FA:
 *   POST /login → { mfaRequired: true, mfaToken } → POST /login/2fa {mfaToken, code} → tokens.
 */
@Service
public class MfaService {

    private static final String ISSUER_LABEL = "Kiosko";
    private static final int RECOVERY_CODE_COUNT = 8;

    private final UserRepository users;
    private final MfaChallengeRepository challenges;
    private final RecoveryCodeRepository recoveryCodes;
    private final TotpService totp;
    private final SecretCipher cipher;
    private final TokenIssuer tokenIssuer;
    private final PasswordEncoder passwordEncoder;
    private final MailService mail;
    private final AuthProperties properties;
    private final Clock clock;
    private final Base32 base32 = new Base32();

    public MfaService(UserRepository users, MfaChallengeRepository challenges, RecoveryCodeRepository recoveryCodes,
                      TotpService totp, SecretCipher cipher, TokenIssuer tokenIssuer,
                      PasswordEncoder passwordEncoder, MailService mail, AuthProperties properties, Clock clock) {
        this.users = users;
        this.challenges = challenges;
        this.recoveryCodes = recoveryCodes;
        this.totp = totp;
        this.cipher = cipher;
        this.tokenIssuer = tokenIssuer;
        this.passwordEncoder = passwordEncoder;
        this.mail = mail;
        this.properties = properties;
        this.clock = clock;
    }

    // ============================================================================ LOGIN (paso 2)

    /** Lo llama AuthService.login cuando la contraseña fue correcta. Corre en su misma transacción. */
    public String startChallenge(User user) {
        Instant now = Instant.now(clock);
        String raw = SecureTokens.generate();
        challenges.save(new MfaChallenge(user.getId(), SecureTokens.sha256Hex(raw),
                now.plus(properties.mfaChallengeTtl()), now));
        return raw;
    }

    /**
     * noRollbackFor: los intentos fallidos deben guardarse aunque lancemos la excepción.
     *
     * Dos contadores protegen contra probar códigos a ciegas:
     *   - attempts del reto: máximo 5 por mfaToken.
     *   - failed_login_attempts del USUARIO (el mismo del bloqueo por contraseña): cada código malo
     *     suma. Así, pedir mfaTokens nuevos una y otra vez no sirve: al 5to fallo la cuenta se bloquea.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse completeLogin(String mfaToken, String code, ClientInfo client) {
        Instant now = Instant.now(clock);
        MfaChallenge challenge = challenges.findByTokenHash(SecureTokens.sha256Hex(mfaToken))
                .filter(c -> c.isUsable(now, properties.maxMfaAttempts()))
                .orElseThrow(ApiException::invalidToken);
        User user = users.findById(challenge.getUserId())
                .filter(User::isTotpEnabled)
                .orElseThrow(ApiException::invalidToken);
        if (user.isLocked(now)) {
            throw ApiException.accountLocked();
        }

        if (!verifyTotpOrRecoveryCode(user, code, now)) {
            challenge.registerFailedAttempt();
            if (user.registerFailedLogin(properties.maxFailedLogins(), properties.lockoutDuration(), now)) {
                mail.sendAccountLocked(user);
            }
            throw ApiException.invalidMfaCode();
        }
        challenge.markUsed(now);
        user.registerSuccessfulLogin(now);
        return tokenIssuer.issueNewSession(user, List.of("pwd", "otp"), client);
    }

    // ============================================================================ ACTIVACIÓN

    @Transactional
    public TotpSetupResponse setup(UUID userId) {
        User user = findUser(userId);
        if (user.isTotpEnabled()) {
            throw ApiException.badRequest("MFA_ALREADY_ENABLED", "El 2FA ya está activo. Desactívalo antes de configurar otro.");
        }
        String secret = totp.generateSecret();
        user.startTotpEnrollment(cipher.encrypt(secret, user.getId().toString()), Instant.now(clock));
        return new TotpSetupResponse(secret, totp.otpauthUri(ISSUER_LABEL, user.getEmail(), secret));
    }

    @Transactional
    public RecoveryCodesResponse enable(UUID userId, String password, String code) {
        User user = findUser(userId);
        if (user.isTotpEnabled()) {
            throw ApiException.badRequest("MFA_ALREADY_ENABLED", "El 2FA ya está activo");
        }
        if (!PasswordPolicy.fitsBcrypt(password) || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw ApiException.invalidCredentials();
        }
        if (user.getTotpSecretEncrypted() == null) {
            throw ApiException.badRequest("MFA_NOT_STARTED", "Primero llama a POST /api/auth/2fa/setup");
        }
        String secret = cipher.decrypt(user.getTotpSecretEncrypted(), user.getId().toString());
        OptionalLong step = totp.verify(secret, code, null);
        if (step.isEmpty()) {
            throw ApiException.invalidMfaCode();
        }
        Instant now = Instant.now(clock);
        user.enableTotp(step.getAsLong(), now);
        List<String> codes = regenerateRecoveryCodes(user.getId(), now);
        mail.sendTwoFactorChanged(user, true);
        return new RecoveryCodesResponse(codes);
    }

    @Transactional
    public void disable(UUID userId, String password, String code) {
        User user = findUser(userId);
        if (!user.isTotpEnabled()) {
            throw ApiException.badRequest("MFA_NOT_ENABLED", "El 2FA no está activo");
        }
        // Para apagar una protección pedimos AMBAS cosas: contraseña y un código válido.
        if (!PasswordPolicy.fitsBcrypt(password) || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw ApiException.invalidCredentials();
        }
        Instant now = Instant.now(clock);
        if (!verifyTotpOrRecoveryCode(user, code, now)) {
            throw ApiException.invalidMfaCode();
        }
        user.disableTotp(now);
        recoveryCodes.deleteAllForUser(user.getId());
        mail.sendTwoFactorChanged(user, false);
    }

    // ============================================================================ internos

    /** 6 dígitos → TOTP. Otro formato (ABCD-EFGH) → código de recuperación de un solo uso. */
    private boolean verifyTotpOrRecoveryCode(User user, String code, Instant now) {
        String trimmed = code.trim();
        if (trimmed.matches("\\d{6}")) {
            String secret = cipher.decrypt(user.getTotpSecretEncrypted(), user.getId().toString());
            OptionalLong step = totp.verify(secret, trimmed, user.getTotpLastUsedStep());
            step.ifPresent(s -> user.markTotpStepUsed(s, now));
            return step.isPresent();
        }
        String hash = SecureTokens.sha256Hex(normalizeRecoveryCode(trimmed));
        return recoveryCodes.findFirstByUserIdAndCodeHashAndUsedAtIsNull(user.getId(), hash)
                .map(recovery -> {
                    recovery.markUsed(now);
                    return true;
                })
                .orElse(false);
    }

    /** 8 códigos de 8 caracteres Base32 (40 bits de azar cada uno), mostrados como ABCD-EFGH. */
    private List<String> regenerateRecoveryCodes(UUID userId, Instant now) {
        recoveryCodes.deleteAllForUser(userId);
        List<String> plain = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
            String raw = base32.encodeAsString(SecureTokens.randomBytes(5));
            String formatted = raw.substring(0, 4) + "-" + raw.substring(4, 8);
            plain.add(formatted);
            recoveryCodes.save(new RecoveryCode(userId, SecureTokens.sha256Hex(normalizeRecoveryCode(formatted)), now));
        }
        return plain;
    }

    private static String normalizeRecoveryCode(String code) {
        return code.replace("-", "").replace(" ", "").toUpperCase(Locale.ROOT);
    }

    private User findUser(UUID userId) {
        return users.findById(userId).orElseThrow(() -> ApiException.notFound("Usuario no encontrado"));
    }
}
