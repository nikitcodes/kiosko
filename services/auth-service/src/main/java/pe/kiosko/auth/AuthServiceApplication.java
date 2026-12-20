package pe.kiosko.auth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * PUNTO DE ENTRADA DE auth-service.
 *
 * - @SpringBootApplication: activa la auto-configuración de Spring Boot y escanea este paquete
 *   (pe.kiosko.auth) y sus subpaquetes buscando clases anotadas (@Component, @Service,
 *   @RestController, @Configuration...) para crearlas como "beans" (objetos administrados por Spring).
 * - @ConfigurationPropertiesScan: registra los records anotados con @ConfigurationProperties
 *   (ver {@link pe.kiosko.auth.config.AuthProperties}).
 * - @EnableScheduling: habilita los métodos @Scheduled (ver la limpieza de tokens vencidos).
 * - @EnableAsync: habilita @Async (los correos se envían en otro hilo, ver MailService).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
@EnableAsync
public class AuthServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuthServiceApplication.class, args);
    }
}
