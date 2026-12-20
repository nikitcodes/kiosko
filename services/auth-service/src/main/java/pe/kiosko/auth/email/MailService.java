package pe.kiosko.auth.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import pe.kiosko.auth.config.AuthProperties;
import pe.kiosko.auth.user.User;

/**
 * ENVÍO DE CORREOS DE SEGURIDAD (por SMTP; en local los atrapa Mailpit: http://localhost:8025).
 *
 * ¿Por qué auth-service manda estos correos directamente y no notification-service vía Kafka?
 * Porque llevan TOKENS SECRETOS (enlaces de verificación/reseteo). Si viajaran por Kafka quedarían
 * guardados días en el tópico, visibles para cualquiera con acceso al broker. Así el secreto nunca
 * sale de la frontera de auth-service. Los correos de pedidos (sin secretos) sí van por Kafka.
 *
 * Si el SMTP falla, solo registramos el error: no queremos que un problema de correo impida
 * registrarse. El usuario puede pedir que se reenvíe el enlace.
 *
 * @Async: cada envío corre en OTRO hilo y la petición HTTP no lo espera. Además de responder más
 * rápido, evita una fuga por tiempo: si "olvidé mi contraseña" tardara 300 ms cuando el correo existe
 * (por el SMTP) y 5 ms cuando no, midiendo tiempos se sabría quién tiene cuenta.
 * Ojo: @Async funciona por proxy, así que va en los métodos PÚBLICOS que llaman otras clases;
 * el método privado send() no puede llevarlo (una llamada interna no pasa por el proxy).
 */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final JavaMailSender mailSender;
    private final AuthProperties properties;

    public MailService(JavaMailSender mailSender, AuthProperties properties) {
        this.mailSender = mailSender;
        this.properties = properties;
    }

    @Async
    public void sendVerification(User user, String rawToken) {
        String link = properties.publicBaseUrl() + "/api/auth/verify-email?token=" + rawToken;
        send(user.getEmail(), "Verifica tu correo en Kiosko",
                "Hola " + user.getFullName() + ",\n\n"
                        + "Para activar tu cuenta abre este enlace (vence en "
                        + properties.emailVerificationTtl().toHours() + " horas):\n\n" + link + "\n\n"
                        + "Si no creaste esta cuenta, ignora este mensaje.");
    }

    @Async
    public void sendAlreadyRegistered(User user) {
        send(user.getEmail(), "Intento de registro con tu correo",
                "Hola " + user.getFullName() + ",\n\n"
                        + "Alguien intentó crear una cuenta con este correo, pero ya tienes una.\n"
                        + "Si fuiste tú y olvidaste tu contraseña, usa la opción de recuperarla.\n"
                        + "Si no fuiste tú, no necesitas hacer nada.");
    }

    @Async
    public void sendPasswordReset(User user, String rawToken) {
        send(user.getEmail(), "Recupera tu contraseña de Kiosko",
                "Hola " + user.getFullName() + ",\n\n"
                        + "Recibimos una solicitud para cambiar tu contraseña. Tu código (vence en "
                        + properties.passwordResetTtl().toMinutes() + " minutos) es:\n\n" + rawToken + "\n\n"
                        + "Úsalo en POST /api/auth/password/reset junto con tu nueva contraseña.\n"
                        + "Si no lo pediste, ignora este correo: tu contraseña no cambiará.");
    }

    @Async
    public void sendPasswordChanged(User user) {
        send(user.getEmail(), "Tu contraseña cambió",
                "Hola " + user.getFullName() + ",\n\n"
                        + "La contraseña de tu cuenta se cambió y cerramos todas tus sesiones.\n"
                        + "Si no fuiste tú, recupera tu cuenta de inmediato.");
    }

    @Async
    public void sendAccountLocked(User user) {
        send(user.getEmail(), "Bloqueamos temporalmente tu cuenta",
                "Hola " + user.getFullName() + ",\n\n"
                        + "Detectamos varios intentos fallidos de inicio de sesión y bloqueamos tu cuenta por "
                        + properties.lockoutDuration().toMinutes() + " minutos.\n"
                        + "Si no fuiste tú, te recomendamos cambiar tu contraseña y activar el 2FA.");
    }

    @Async
    public void sendTwoFactorChanged(User user, boolean enabled) {
        send(user.getEmail(), enabled ? "Activaste la verificación en dos pasos" : "Desactivaste la verificación en dos pasos",
                "Hola " + user.getFullName() + ",\n\n"
                        + (enabled ? "La verificación en dos pasos (2FA) quedó ACTIVADA en tu cuenta."
                                   : "La verificación en dos pasos (2FA) quedó DESACTIVADA en tu cuenta.")
                        + "\nSi no fuiste tú, cambia tu contraseña de inmediato.");
    }

    private void send(String to, String subject, String body) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.mailFrom());
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        try {
            mailSender.send(message);
        } catch (MailException e) {
            log.error("No se pudo enviar el correo '{}': {}", subject, e.getMessage());
        }
    }
}
