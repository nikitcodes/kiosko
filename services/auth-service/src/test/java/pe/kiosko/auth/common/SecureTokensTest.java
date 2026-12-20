package pe.kiosko.auth.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SecureTokensTest {

    @Test
    void generaTokensUnicosYUrlSafe() {
        String a = SecureTokens.generate();
        String b = SecureTokens.generate();
        assertThat(a).isNotEqualTo(b).hasSize(43).matches("[A-Za-z0-9_-]+");
    }

    @Test
    void elHashEsDeterministaYDe64Caracteres() {
        assertThat(SecureTokens.sha256Hex("hola")).isEqualTo(SecureTokens.sha256Hex("hola")).hasSize(64);
    }
}
