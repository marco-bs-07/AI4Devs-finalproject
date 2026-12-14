-- HU-11 · TAV-BE-09: catálogo de bancos y servicios de pago (readme §3, RN-06).
-- Dos niveles de habilitación (decisión de Marco): banco.vigente (opera en general) y
-- banco_servicio.habilitado (puede operar en ese servicio; p. ej. TEF sí y LBTR no).

CREATE TABLE banco (
    codigo   varchar(3)   PRIMARY KEY CHECK (codigo ~ '^[0-9]{3}$'),
    nombre   varchar(120) NOT NULL,
    rut      varchar(12)  NOT NULL UNIQUE CHECK (rut ~ '^[1-9][0-9]{0,8}-[0-9K]$'),
    vigente  boolean      NOT NULL DEFAULT true
);

CREATE TABLE banco_servicio (
    banco_codigo  varchar(3)  NOT NULL REFERENCES banco (codigo),
    servicio      varchar(10) NOT NULL CHECK (servicio IN ('LBTR', 'TEF')),
    habilitado    boolean     NOT NULL DEFAULT true,
    PRIMARY KEY (banco_codigo, servicio)
);
