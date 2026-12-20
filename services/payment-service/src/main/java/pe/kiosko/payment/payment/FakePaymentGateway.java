package pe.kiosko.payment.payment;

import java.math.BigDecimal;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/**
 * PASARELA DE PAGO SIMULADA. En la vida real aquí llamarías a Culqi, Niubiz, Stripe, MercadoPago...
 *
 * Reglas para que puedas provocar cada caso:
 *   - monto > max-amount (5000)      → SIEMPRE rechaza (compra 2 laptops para verlo)
 *   - azar < failure-rate (20%)      → rechaza ("fondos insuficientes")
 *   - en otro caso                   → aprueba
 *
 * IMPORTANTE (en una pasarela real): los datos de la tarjeta NUNCA pasan por tu backend; el frontend
 * los manda directo a la pasarela (tokenización) y tú solo recibes un token. Así cumples PCI-DSS.
 */
@Component
public class FakePaymentGateway {

    private final PaymentProperties properties;

    public FakePaymentGateway(PaymentProperties properties) {
        this.properties = properties;
    }

    public Result charge(BigDecimal amount) {
        if (amount.compareTo(properties.maxAmount()) > 0) {
            return Result.declined("Monto supera el límite de " + properties.maxAmount());
        }
        if (ThreadLocalRandom.current().nextDouble() < properties.failureRate()) {
            return Result.declined("Fondos insuficientes (fallo simulado)");
        }
        return Result.approved();
    }

    public record Result(boolean approved, String reason) {
        static Result approved() {
            return new Result(true, null);
        }

        static Result declined(String reason) {
            return new Result(false, reason);
        }
    }
}
