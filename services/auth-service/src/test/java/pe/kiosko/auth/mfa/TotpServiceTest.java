package pe.kiosko.auth.mfa;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.apache.commons.codec.binary.Base32;
import org.junit.jupiter.api.Test;

/**
 * Pruebas del TOTP con los VECTORES OFICIALES del RFC 6238 (Apéndice B).
 * Si nuestro algoritmo produce los mismos números que el estándar, es compatible con
 * Google Authenticator, Microsoft Authenticator, Authy, etc.
 *
 * El RFC usa 8 dígitos; nosotros usamos 6, que son los ÚLTIMOS 6 de esos valores.
 */
class TotpServiceTest {

    /** Secreto del RFC: los bytes ASCII de "12345678901234567890". */
    private static final byte[] RFC_SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void generaLosCodigosDelRfc6238() {
        assertThat(TotpService.generateCode(RFC_SECRET, 59 / 30)).isEqualTo("287082");          // 94287082
        assertThat(TotpService.generateCode(RFC_SECRET, 1111111109L / 30)).isEqualTo("081804"); // 07081804
        assertThat(TotpService.generateCode(RFC_SECRET, 1234567890L / 30)).isEqualTo("005924"); // 89005924
        assertThat(TotpService.generateCode(RFC_SECRET, 2000000000L / 30)).isEqualTo("279037"); // 69279037
    }

    @Test
    void aceptaElCodigoActualYRechazaReusarlo() {
        Clock fixed = Clock.fixed(Instant.ofEpochSecond(1_234_567_890L), ZoneOffset.UTC);
        TotpService totp = new TotpService(fixed);
        String secret = new Base32().encodeAsString(RFC_SECRET);

        var step = totp.verify(secret, "005924", null);
        assertThat(step).isPresent();
        // Mismo código con lastUsedStep = el paso ya usado → rechazado (anti-replay)
        assertThat(totp.verify(secret, "005924", step.getAsLong())).isEmpty();
    }

    @Test
    void rechazaCodigosConFormatoInvalido() {
        TotpService totp = new TotpService(Clock.systemUTC());
        String secret = totp.generateSecret();
        assertThat(totp.verify(secret, "12345", null)).isEmpty();
        assertThat(totp.verify(secret, "abcdef", null)).isEmpty();
        assertThat(secret).hasSize(32).matches("[A-Z2-7]+");
    }
}
