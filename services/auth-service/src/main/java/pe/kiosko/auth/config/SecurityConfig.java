package pe.kiosko.auth.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * REGLAS DE SEGURIDAD HTTP DE auth-service.
 *
 * Spring Security funciona como una cadena de FILTROS que se ejecutan ANTES de llegar al controller.
 * Aquí definimos esa cadena ({@link SecurityFilterChain}):
 *
 *   petición → [filtro BearerToken: lee "Authorization: Bearer xxx" y valida el JWT]
 *            → [filtro de autorización: ¿esta ruta es pública? ¿tiene el rol necesario?]
 *            → controller
 *
 * Las rutas de login/registro son públicas (obvio: aún no tienes token). Las demás exigen JWT.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // CSRF protege a apps que usan COOKIES de sesión. Nosotros usamos tokens en el header
                // Authorization, que el navegador NO envía solo, así que CSRF no aplica.
                .csrf(AbstractHttpConfigurer::disable)
                // STATELESS: el servidor no guarda sesión (no hay JSESSIONID). Cada petición se
                // autentica sola con su JWT. Esto permite tener varias instancias del servicio.
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Endpoints públicos del flujo de autenticación
                        .requestMatchers(HttpMethod.POST,
                                "/api/auth/register",
                                "/api/auth/login",
                                "/api/auth/login/2fa",
                                "/api/auth/refresh",
                                "/api/auth/logout",
                                "/api/auth/verify-email/resend",
                                "/api/auth/password/forgot",
                                "/api/auth/password/reset").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/auth/verify-email",
                                "/.well-known/jwks.json",
                                "/actuator/health/**").permitAll()
                        // Solo administradores (el claim roles=["ADMIN"] se vuelve ROLE_ADMIN)
                        .requestMatchers("/api/auth/admin/**").hasRole("ADMIN")
                        // Todo lo demás (/me, /2fa/*, /password/change, /logout-all) exige un JWT válido
                        .anyRequest().authenticated())
                // Activa la validación de "Authorization: Bearer <jwt>" usando el JwtDecoder de JwtConfig
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()));
        return http.build();
    }

    /**
     * Cómo se guardan las contraseñas.
     *
     * createDelegatingPasswordEncoder() usa BCrypt por defecto y guarda el hash con un prefijo:
     *   {bcrypt}$2a$10$N9qo8uLOickgx2ZMRZoMye...
     * El prefijo indica el algoritmo. Si mañana cambias a Argon2, los hashes viejos siguen
     * funcionando y se pueden "actualizar" en el siguiente login (ver upgradeEncoding en AuthService).
     *
     * BCrypt es LENTO a propósito (~100 ms por intento): para el usuario no se nota, pero a un
     * atacante que robó la BD le cuesta años probar millones de contraseñas.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
