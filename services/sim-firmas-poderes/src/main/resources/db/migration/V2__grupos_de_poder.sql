-- Grupos de poderes por cuenta cargo y sus miembros (readme §3, HU-12b).
CREATE TABLE grupo_poder (
    id           uuid         PRIMARY KEY,
    cuenta       varchar(20)  NOT NULL,
    rut_empresa  varchar(12)  NOT NULL,
    nombre       varchar(80)  NOT NULL,
    tipo         varchar(10)  NOT NULL CONSTRAINT ck_grupo_poder_tipo CHECK (tipo IN ('INDIVIDUAL', 'CONJUNTO')),
    monto_limite numeric(15,0) NOT NULL CONSTRAINT ck_grupo_poder_monto_limite CHECK (monto_limite > 0),
    vigente      boolean      NOT NULL DEFAULT true
);

CREATE INDEX ix_grupo_poder_cuenta ON grupo_poder (cuenta);

CREATE TABLE grupo_miembro (
    grupo_id      uuid         NOT NULL CONSTRAINT fk_grupo_miembro_grupo REFERENCES grupo_poder (id),
    rut_apoderado varchar(12)  NOT NULL,
    nombre        varchar(120) NOT NULL,
    PRIMARY KEY (grupo_id, rut_apoderado)
);
