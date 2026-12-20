package pe.kiosko.auth.user;

import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.kiosko.auth.config.AuthProperties;
import pe.kiosko.auth.password.PasswordPolicy;

/**
 * CREA EL PRIMER ADMINISTRADOR AL ARRANCAR (si se configuró ADMIN_EMAIL y ADMIN_PASSWORD).
 *
 * ¿Por qué no un INSERT en el script SQL? Porque tendríamos que escribir un hash de contraseña
 * conocido dentro del repositorio = credencial por defecto (un error de seguridad clásico).
 * Así, la contraseña vive solo en tu .env, que no se sube a Git.
 *
 * ApplicationRunner: Spring ejecuta run() una vez, cuando la aplicación terminó de arrancar.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AuthProperties properties;
    private final Clock clock;

    public AdminBootstrap(UserRepository users, PasswordEncoder passwordEncoder,
                          PasswordPolicy passwordPolicy, AuthProperties properties, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        AuthProperties.Admin admin = properties.admin();
        if (admin == null || isBlank(admin.email()) || isBlank(admin.password())) {
            log.info("ADMIN_EMAIL/ADMIN_PASSWORD no configurados: no se crea administrador inicial");
            return;
        }
        String email = admin.email().trim().toLowerCase();
        if (users.existsByEmail(email)) {
            return;
        }
        passwordPolicy.validate(admin.password(), email);
        Instant now = Instant.now(clock);
        User user = new User(email, passwordEncoder.encode(admin.password()), "Administrador", Role.ADMIN, now);
        user.verifyEmail(now);
        users.save(user);
        log.info("Administrador inicial creado: {}", email);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
