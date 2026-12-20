package pe.kiosko.auth.common;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Datos del dispositivo que inicia sesión. Se guardan con cada refresh token para poder
 * auditar sesiones ("¿quién entró desde este navegador?").
 *
 * Nota sobre la IP: getRemoteAddr() devuelve la IP de quien nos llamó; detrás del gateway sería
 * la IP del gateway. El gateway AGREGA al final del header X-Forwarded-For la IP real del cliente:
 *     X-Forwarded-For: <lo que haya mandado el cliente>, <IP que vio el gateway>
 * Tomamos el ÚLTIMO valor porque es el único que puso alguien de confianza (el gateway). Los
 * primeros los puede inventar cualquier cliente. Esto solo es válido porque auth-service no está
 * expuesto directamente a Internet (solo se llega a él a través del gateway).
 */
public record ClientInfo(String userAgent, String ipAddress) {

    public static ClientInfo from(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = (forwarded != null && !forwarded.isBlank())
                ? forwarded.substring(forwarded.lastIndexOf(',') + 1).trim()
                : request.getRemoteAddr();
        return new ClientInfo(truncate(request.getHeader("User-Agent"), 255), truncate(ip, 64));
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
