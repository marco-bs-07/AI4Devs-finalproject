-- HU-01 · TAV-DB-02: identidad, empresas y funcionalidades (readme §3).
-- Diferencia con el readme: totp_secreto_cifrado es NULL hasta HU-10 (la semilla cifrada depende
-- de TOTP_CIPHER_KEY, aleatoria por instalación).

CREATE TABLE usuario (
    id                    uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    rut                   varchar(12)  NOT NULL UNIQUE,
    nombre                varchar(120) NOT NULL,
    email                 varchar(160) NOT NULL,
    password_hash         varchar(72)  NOT NULL,
    totp_secreto_cifrado  bytea,
    totp_ultimo_paso      bigint,
    intentos_fallidos     smallint     NOT NULL DEFAULT 0,
    bloqueado_hasta       timestamptz,
    activo                boolean      NOT NULL DEFAULT true,
    creado_en             timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT usuario_rut_formato CHECK (rut ~ '^[1-9][0-9]{0,8}-[0-9K]$')
);

CREATE TABLE empresa (
    id            uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    rut           varchar(12)  NOT NULL UNIQUE,
    razon_social  varchar(160) NOT NULL,
    activa        boolean      NOT NULL DEFAULT true,
    CONSTRAINT empresa_rut_formato CHECK (rut ~ '^[1-9][0-9]{0,8}-[0-9K]$')
);

CREATE TABLE usuario_empresa (
    id          uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    usuario_id  uuid        NOT NULL REFERENCES usuario (id),
    empresa_id  uuid        NOT NULL REFERENCES empresa (id),
    tipo        varchar(10) NOT NULL CHECK (tipo IN ('DELEGADO', 'APODERADO')),
    activo      boolean     NOT NULL DEFAULT true,
    CONSTRAINT usuario_empresa_unica UNIQUE (usuario_id, empresa_id)
);
CREATE INDEX usuario_empresa_usuario_idx ON usuario_empresa (usuario_id);

CREATE TABLE funcionalidad (
    codigo       varchar(20)  PRIMARY KEY,
    descripcion  varchar(120) NOT NULL
);

INSERT INTO funcionalidad (codigo, descripcion) VALUES
    ('REGISTRAR', 'Registrar transferencias de alto valor'),
    ('FIRMAR',    'Firmar operaciones (solo apoderados)'),
    ('LIBERAR',   'Liberar operaciones firmadas'),
    ('ANULAR',    'Anular operaciones no liberadas'),
    ('CONSULTAR', 'Consultar operaciones y su detalle');

CREATE TABLE usuario_empresa_funcionalidad (
    usuario_empresa_id    uuid        NOT NULL REFERENCES usuario_empresa (id) ON DELETE CASCADE,
    funcionalidad_codigo  varchar(20) NOT NULL REFERENCES funcionalidad (codigo),
    PRIMARY KEY (usuario_empresa_id, funcionalidad_codigo)
);

-- Regla: FIRMAR solo se asigna a un usuario de tipo APODERADO en esa empresa (readme §3.2).
CREATE FUNCTION validar_firmar_solo_apoderado() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.funcionalidad_codigo = 'FIRMAR' AND NOT EXISTS (
        SELECT 1 FROM usuario_empresa ue
        WHERE ue.id = NEW.usuario_empresa_id AND ue.tipo = 'APODERADO'
    ) THEN
        RAISE EXCEPTION 'FIRMAR solo puede asignarse a un APODERADO (usuario_empresa %)', NEW.usuario_empresa_id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER firmar_solo_apoderado
    BEFORE INSERT OR UPDATE ON usuario_empresa_funcionalidad
    FOR EACH ROW EXECUTE FUNCTION validar_firmar_solo_apoderado();

-- La misma regla desde el otro lado: no se puede degradar a DELEGADO una relación que tiene FIRMAR.
CREATE FUNCTION validar_tipo_con_firmar() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.tipo <> 'APODERADO' AND EXISTS (
        SELECT 1 FROM usuario_empresa_funcionalidad uef
        WHERE uef.usuario_empresa_id = NEW.id AND uef.funcionalidad_codigo = 'FIRMAR'
    ) THEN
        RAISE EXCEPTION 'Una relación con FIRMAR debe ser APODERADO (usuario_empresa %)', NEW.id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tipo_con_firmar
    BEFORE UPDATE OF tipo ON usuario_empresa
    FOR EACH ROW EXECUTE FUNCTION validar_tipo_con_firmar();
