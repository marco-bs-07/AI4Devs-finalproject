-- HU-04 (TAV-DB-01 parcial): firmas aceptadas de los apoderados (readme §3.2). Las rechazadas solo van al historial.
CREATE TABLE firma (
    id               uuid         PRIMARY KEY,
    operacion_id     uuid         NOT NULL REFERENCES operacion (id) ON DELETE RESTRICT,
    usuario_id       uuid         NOT NULL,
    rut_firmante     varchar(12)  NOT NULL,
    resultado        varchar(8)   NOT NULL,
    -- Solo en la firma que completó un grupo (RN-12)
    grupo_completado varchar(80),
    firmado_en       timestamptz  NOT NULL,
    -- RN-11: un apoderado firma una sola vez cada operación (también ante dos peticiones simultáneas)
    CONSTRAINT firma_operacion_usuario_uk UNIQUE (operacion_id, usuario_id),
    CONSTRAINT firma_resultado_ck CHECK (resultado IN ('PARCIAL', 'COMPLETA')),
    CONSTRAINT firma_grupo_ck CHECK ((resultado = 'COMPLETA') = (grupo_completado IS NOT NULL))
);
-- El UNIQUE ya indexa (operacion_id, usuario_id): sirve para buscar las firmas de una operación.
