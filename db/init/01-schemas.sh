#!/bin/sh
# Se ejecuta una sola vez, al crear el volumen de PostgreSQL (docker-entrypoint-initdb.d).
# Database per service: un schema y un usuario por servicio, con permisos solo sobre su schema.
set -eu

crear() { # $1 = usuario y schema, $2 = contraseña
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
       -v usuario="$1" -v clave="$2" <<'SQL'
CREATE ROLE :"usuario" LOGIN PASSWORD :'clave';
CREATE SCHEMA :"usuario" AUTHORIZATION :"usuario";
ALTER ROLE :"usuario" SET search_path = :"usuario";
GRANT CONNECT ON DATABASE :"DBNAME" TO :"usuario";
SQL
  echo "schema y usuario '$1' creados"
}

# Nadie se conecta a la base por defecto salvo los usuarios de servicio
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
     -c "REVOKE ALL ON DATABASE \"$POSTGRES_DB\" FROM PUBLIC; REVOKE ALL ON SCHEMA public FROM PUBLIC;"

crear usuarios    "$DB_PASSWORD_USUARIOS"
crear operaciones "$DB_PASSWORD_OPERACIONES"
crear feriados    "$DB_PASSWORD_FERIADOS"
crear bancos      "$DB_PASSWORD_BANCOS"
crear poderes     "$DB_PASSWORD_PODERES"
crear core        "$DB_PASSWORD_CORE"
