#!/bin/bash
# =====================================================================================
# CREA UNA BASE DE DATOS Y UN USUARIO POR MICROSERVICIO  (patrón "Database per Service")
# =====================================================================================
# PostgreSQL ejecuta automáticamente los scripts de /docker-entrypoint-initdb.d SOLO la primera
# vez que arranca con el volumen vacío. Si cambias contraseñas en .env después, borra el volumen:
#     docker compose down -v
#
# Un solo contenedor de PostgreSQL (para ahorrar RAM), pero 6 bases SEPARADAS con 6 usuarios.
# order_user no puede leer auth_db: el aislamiento es real aunque compartan el servidor.
# =====================================================================================
set -euo pipefail

create_db() {
  local db="$1" user="$2" pass="$3"
  echo ">> creando base $db (dueño $user)"
  # -v define variables de psql; :"user" las inserta como identificador y :'pass' como texto,
  # escapando comillas correctamente (evita inyección SQL aunque la contraseña tenga símbolos).
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
       -v db="$db" -v user="$user" -v pass="$pass" <<'EOSQL'
CREATE USER :"user" WITH PASSWORD :'pass';
CREATE DATABASE :"db" OWNER :"user";
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
EOSQL
}

create_db auth_db         auth_user         "$AUTH_DB_PASSWORD"
create_db catalog_db      catalog_user      "$CATALOG_DB_PASSWORD"
create_db order_db        order_user        "$ORDER_DB_PASSWORD"
create_db inventory_db    inventory_user    "$INVENTORY_DB_PASSWORD"
create_db payment_db      payment_user      "$PAYMENT_DB_PASSWORD"
create_db notification_db notification_user "$NOTIFICATION_DB_PASSWORD"
