-- HU-03 (TAV-DB-01 parcial): bitácora inmutable de eventos de la operación (readme §3.2).
CREATE TABLE historial_estado (
    id              uuid         PRIMARY KEY,
    operacion_id    uuid         NOT NULL REFERENCES operacion (id) ON DELETE RESTRICT,
    estado_anterior varchar(15),
    estado_nuevo    varchar(15)  NOT NULL,
    evento          varchar(30)  NOT NULL,
    usuario_id      uuid,
    detalle         varchar(255),
    ocurrido_en     timestamptz  NOT NULL,
    CONSTRAINT historial_estado_nuevo_ck CHECK (estado_nuevo IN
        ('REGISTRADA', 'FIRMA_PARCIAL', 'FIRMADA', 'LIBERADA', 'RECHAZADA', 'ANULADA', 'CADUCADA')),
    CONSTRAINT historial_estado_anterior_ck CHECK (estado_anterior IS NULL OR estado_anterior IN
        ('REGISTRADA', 'FIRMA_PARCIAL', 'FIRMADA', 'LIBERADA', 'RECHAZADA', 'ANULADA', 'CADUCADA')),
    CONSTRAINT historial_evento_ck CHECK (evento IN
        ('REGISTRO', 'FIRMA', 'FIRMA_RECHAZADA', 'LIBERACION', 'CARGO_PROGRAMADO', 'RECHAZO_CORE', 'ANULACION',
         'CADUCIDAD'))
);

CREATE INDEX idx_historial_operacion_ocurrido ON historial_estado (operacion_id, ocurrido_en);
