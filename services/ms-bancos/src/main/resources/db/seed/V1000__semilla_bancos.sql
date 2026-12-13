-- Bancos ficticios de demo (readme §1.4). Solo perfiles local/demo. RUT normalizados sin puntos, DV módulo 11.
INSERT INTO banco (codigo, nombre, rut, vigente) VALUES
    ('101', 'Banco Austral',         '97101000-2', true),
    ('102', 'Banco Cordillera',      '97102000-8', true),
    ('103', 'Banco Valle Central',   '97103000-3', true),
    ('104', 'Banco Litoral',         '97104000-9', true),
    ('105', 'Banco Patagonia Norte', '97105000-4', true),
    ('106', 'Banco Andino',          '97106000-K', true),
    ('107', 'Banco Boreal',          '97107000-5', false);

INSERT INTO banco_servicio (banco_codigo, servicio, habilitado) VALUES
    ('101', 'LBTR', true),  ('101', 'TEF', true),
    ('102', 'LBTR', true),  ('102', 'TEF', true),
    ('103', 'LBTR', true),  ('103', 'TEF', true),
    ('104', 'LBTR', true),
    ('105', 'TEF',  true),
    -- Andino: deshabilitado para LBTR (alto valor), habilitado para TEF (bajo valor)
    ('106', 'LBTR', false), ('106', 'TEF', true),
    -- Boreal: no vigente; sus habilitaciones no cuentan
    ('107', 'LBTR', true),  ('107', 'TEF', true);
