package pe.kiosko.auth.email;

/** Para qué sirve un token de un solo uso. Un token de verificación NO sirve para resetear contraseña. */
public enum TokenPurpose {
    EMAIL_VERIFICATION,
    PASSWORD_RESET
}
