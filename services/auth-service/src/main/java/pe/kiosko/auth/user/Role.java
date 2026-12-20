package pe.kiosko.auth.user;

/**
 * Roles del sistema. Viajan dentro del JWT en el claim "roles" y cada servicio decide qué
 * permite según el rol (por ejemplo, solo ADMIN puede crear productos).
 *
 * `enum` = conjunto cerrado de constantes. En la BD se guarda el NOMBRE ("ADMIN") gracias a
 * @Enumerated(EnumType.STRING) en la entidad. Nunca guardes el número (ordinal): si reordenas
 * el enum, todos los datos quedarían corruptos.
 */
public enum Role {
    CUSTOMER,
    ADMIN
}
