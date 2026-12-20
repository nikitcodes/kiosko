package pe.kiosko.inventory.stock;

/** RESERVED → COMMITTED (pago ok) o RESERVED → RELEASED (pago falló). */
public enum ReservationStatus {
    RESERVED,
    COMMITTED,
    RELEASED
}
