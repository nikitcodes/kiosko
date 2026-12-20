package pe.kiosko.auth.password;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import pe.kiosko.auth.common.ApiException;

class PasswordPolicyTest {

    private final PasswordPolicy policy = new PasswordPolicy();

    @Test
    void aceptaUnaFraseLarga() {
        assertThatCode(() -> policy.validate("mi gato come pan los domingos", "ana@mail.com")).doesNotThrowAnyException();
    }

    @Test
    void rechazaCortasComunesRepetitivasOConElCorreo() {
        assertThatThrownBy(() -> policy.validate("corta", "ana@mail.com")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> policy.validate("password123", "ana@mail.com")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> policy.validate("aaaaaaaaaaaa", "ana@mail.com")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> policy.validate("arturo-2026-xyz", "arturo@mail.com")).isInstanceOf(ApiException.class);
    }

    @Test
    void respetaElLimiteDe72BytesDeBcrypt() {
        String setentaYDos = "a1b2c3d4e5".repeat(7) + "xy";          // 72 bytes ASCII
        String conTildes = "ñandú-pingüino-".repeat(4) + "ñandúes";     // < 72 caracteres pero > 72 bytes
        assertThat(PasswordPolicy.fitsBcrypt(setentaYDos)).isTrue();
        assertThat(PasswordPolicy.fitsBcrypt(setentaYDos + "z")).isFalse();
        assertThat(conTildes.length()).isLessThan(72);
        assertThat(PasswordPolicy.fitsBcrypt(conTildes)).isFalse();
        assertThatThrownBy(() -> policy.validate(conTildes, "ana@mail.com")).isInstanceOf(ApiException.class);
    }
}
