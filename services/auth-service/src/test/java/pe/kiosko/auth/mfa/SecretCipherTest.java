package pe.kiosko.auth.mfa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import pe.kiosko.auth.common.SecureTokens;

class SecretCipherTest {

    private final SecretCipher cipher = new SecretCipher(SecureTokens.randomBytes(32));

    @Test
    void cifraYDescifra() {
        String encrypted = cipher.encrypt("JBSWY3DPEHPK3PXP", "user-1");
        assertThat(encrypted).doesNotContain("JBSWY3DPEHPK3PXP");
        assertThat(cipher.decrypt(encrypted, "user-1")).isEqualTo("JBSWY3DPEHPK3PXP");
    }

    @Test
    void cadaCifradoUsaUnIvDistinto() {
        assertThat(cipher.encrypt("mismo", "u")).isNotEqualTo(cipher.encrypt("mismo", "u"));
    }

    @Test
    void fallaSiSeCambiaElUsuarioAsociado() {
        String encrypted = cipher.encrypt("secreto", "user-1");
        assertThatThrownBy(() -> cipher.decrypt(encrypted, "user-2")).isInstanceOf(IllegalStateException.class);
    }
}
