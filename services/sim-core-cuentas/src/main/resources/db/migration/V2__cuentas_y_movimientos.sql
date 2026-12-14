-- HU-12a · TAV-BE-06: cuentas corrientes y movimientos del core simulado (readme §3).
-- Los cargos y reversas son idempotentes por (id_operacion, tipo). El estado del cargo (APLICADO/REVERSADO)
-- se deriva de los movimientos: no hay columna de estado (spec HU-12a).
-- reversa_sin_cargo: reversa que llegó antes que el cargo (timeout del cliente); un cargo posterior de esa
-- operación se rechaza con 409 CARGO_REVERSADO (hallazgo 1 de la revisión adversarial).

CREATE TABLE cuenta (
    numero           varchar(20)    PRIMARY KEY,
    rut_titular      varchar(12)    NOT NULL,
    moneda           char(3)        NOT NULL DEFAULT 'CLP',
    saldo            numeric(15,0)  NOT NULL,
    estado           varchar(10)    NOT NULL,
    simular_timeout  boolean        NOT NULL DEFAULT false,
    version          integer        NOT NULL DEFAULT 0,
    CONSTRAINT cuenta_numero_formato CHECK (numero ~ '^[0-9]{1,20}$'),
    CONSTRAINT cuenta_rut_formato CHECK (rut_titular ~ '^[1-9][0-9]{0,7}-[0-9K]$'),
    CONSTRAINT cuenta_saldo_no_negativo CHECK (saldo >= 0),
    CONSTRAINT cuenta_estado_valido CHECK (estado IN ('ACTIVA', 'BLOQUEADA'))
);

CREATE INDEX cuenta_rut_titular_idx ON cuenta (rut_titular);

CREATE TABLE movimiento (
    id                uuid           PRIMARY KEY,
    cuenta_numero     varchar(20)    NOT NULL REFERENCES cuenta (numero),
    id_operacion      uuid           NOT NULL,
    tipo              varchar(8)     NOT NULL,
    monto             numeric(15,0)  NOT NULL,
    saldo_resultante  numeric(15,0)  NOT NULL,
    creado_en         timestamptz    NOT NULL,
    CONSTRAINT movimiento_tipo_valido CHECK (tipo IN ('CARGO', 'REVERSA')),
    CONSTRAINT movimiento_monto_positivo CHECK (monto > 0),
    CONSTRAINT movimiento_saldo_no_negativo CHECK (saldo_resultante >= 0),
    CONSTRAINT movimiento_operacion_tipo_uk UNIQUE (id_operacion, tipo)
);

CREATE INDEX movimiento_cuenta_idx ON movimiento (cuenta_numero);

CREATE TABLE reversa_sin_cargo (
    id_operacion  uuid         PRIMARY KEY,
    creado_en     timestamptz  NOT NULL
);
