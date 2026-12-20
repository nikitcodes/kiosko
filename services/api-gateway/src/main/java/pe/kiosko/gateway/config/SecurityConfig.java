package pe.kiosko.gateway.config;

import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

/**
 * SEGURIDAD DEL GATEWAY (versión REACTIVA de Spring Security: ServerHttpSecurity en vez de HttpSecurity).
 *
 * Reglas:
 *   - /api/auth/**            → público aquí; auth-service decide (por ej. /me exige token allá).
 *   - GET catálogo/inventario → público (cualquiera puede ver productos y stock).
 *   - todo lo demás           → exige un JWT válido.
 *
 * El JwtDecoder lo crea Spring Boot solo a partir de "jwk-set-uri" en application.yml: descarga la
 * llave pública de auth-service y la guarda en caché.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)       // API con tokens en header, sin cookies
                .cors(Customizer.withDefaults())                  // usa el bean corsConfigurationSource de abajo
                .authorizeExchange(exchange -> exchange
                        .pathMatchers("/api/auth/**").permitAll()
                        .pathMatchers(HttpMethod.GET, "/api/products/**", "/api/inventory/**").permitAll()
                        .pathMatchers("/actuator/health/**").permitAll()
                        .anyExchange().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()));
        return http.build();
    }

    /**
     * CORS: qué ORÍGENES (dominios de frontends) pueden llamar a la API desde un navegador.
     * Hoy no hay frontend; dejamos permitido el típico de desarrollo (Vite en :5173) para el futuro.
     * Nunca uses "*" junto con credenciales: cualquier página web podría usar la sesión del usuario.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of("http://localhost:5173"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
