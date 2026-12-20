package pe.kiosko.payment.payment;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Bloque "kiosko.payment" del application.yml. */
@ConfigurationProperties(prefix = "kiosko.payment")
public record PaymentProperties(double failureRate, BigDecimal maxAmount) {
}
