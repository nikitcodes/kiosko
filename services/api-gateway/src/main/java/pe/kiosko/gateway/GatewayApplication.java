package pe.kiosko.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * API GATEWAY. Casi todo su comportamiento está en application.yml (las RUTAS) y en config/.
 *
 * ¿Qué hace por cada petición?
 *   1. Seguridad: si la ruta no es pública, valida el JWT (firma con la llave pública del JWKS,
 *      vencimiento, issuer, audience). Token malo → 401 sin molestar a ningún microservicio.
 *   2. Rate limiting: en las rutas de login/registro limita peticiones por IP (Redis).
 *   3. Enrutamiento: según el Path decide a qué servicio reenviar (/api/orders/** → order-service).
 *   4. Reenvía el header Authorization tal cual: cada servicio vuelve a validar el JWT por su cuenta
 *      ("defensa en profundidad": si alguien llega a un servicio saltándose el gateway, igual lo frena).
 */
@SpringBootApplication
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
