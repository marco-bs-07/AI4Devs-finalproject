-- HU-08 (TAV-DB-01): bloqueo de los jobs entre instancias (ShedLock). Una fila por job; solo la usa ShedLock.
-- Columnas sin zona: ShedLock con usingDbTime() escribe y compara timezone('utc', CURRENT_TIMESTAMP), es decir,
-- la hora UTC de la base como timestamp sin zona (DDL estándar de ShedLock para PostgreSQL).
CREATE TABLE shedlock (
    name       varchar(64)  PRIMARY KEY,
    lock_until timestamp    NOT NULL,
    locked_at  timestamp    NOT NULL,
    locked_by  varchar(255) NOT NULL
);
