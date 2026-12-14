-- HU-03 (TAV-DB-01 parcial): transferencia de alto valor (readme §3.2). Las tablas firma y shedlock llegan con HU-04/HU-05.
CREATE TABLE operacion (
    id                    uuid          PRIMARY KEY,
    numero                bigint        GENERATED ALWAYS AS IDENTITY (START WITH 1000) NOT NULL,
    empresa_id            uuid          NOT NULL,
    rut_empresa           varchar(12)   NOT NULL,
    cuenta_cargo          varchar(20)   NOT NULL,
    rut_beneficiario      varchar(12)   NOT NULL,
    nombre_beneficiario   varchar(120)  NOT NULL,
    banco_abono_codigo    varchar(3)    NOT NULL,
    -- Nombre del banco al momento del registro (HU-03): la consulta no depende de ms-bancos
    banco_abono_nombre    varchar(120)  NOT NULL,
    cuenta_abono          varchar(20)   NOT NULL,
    monto                 numeric(15,0) NOT NULL,
    moneda                char(3)       NOT NULL DEFAULT 'CLP',
    fecha_curse           date          NOT NULL,
    glosa                 varchar(100),
    estado                varchar(15)   NOT NULL,
    estado_cargo          varchar(12)   NOT NULL DEFAULT 'SIN_CARGO',
    grupo_firma_completa  varchar(80),
    motivo_rechazo        varchar(30),
    usuario_registro_id   uuid          NOT NULL,
    usuario_liberacion_id uuid,
    liberada_en           timestamptz,
    creado_en             timestamptz   NOT NULL,
    actualizado_en        timestamptz   NOT NULL,
    version               integer       NOT NULL DEFAULT 0,
    CONSTRAINT operacion_numero_uk UNIQUE (numero),
    CONSTRAINT operacion_monto_ck CHECK (monto >= 1),
    CONSTRAINT operacion_estado_ck CHECK (estado IN
        ('REGISTRADA', 'FIRMA_PARCIAL', 'FIRMADA', 'LIBERADA', 'RECHAZADA', 'ANULADA', 'CADUCADA')),
    CONSTRAINT operacion_estado_cargo_ck CHECK (estado_cargo IN
        ('SIN_CARGO', 'PENDIENTE', 'EN_PROCESO', 'APLICADO', 'RECHAZADO', 'REVERSADO')),
    CONSTRAINT operacion_motivo_rechazo_ck CHECK (motivo_rechazo IS NULL OR motivo_rechazo IN
        ('SALDO_INSUFICIENTE', 'CUENTA_BLOQUEADA', 'TIMEOUT_CORE'))
);

CREATE INDEX idx_operacion_empresa_estado ON operacion (empresa_id, estado);
CREATE INDEX idx_operacion_curse_estado ON operacion (fecha_curse, estado);
CREATE INDEX idx_operacion_estado_cargo ON operacion (estado_cargo)
    WHERE estado_cargo IN ('PENDIENTE', 'EN_PROCESO');
