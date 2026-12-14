-- HU-11 · TAV-BE-08: feriados legales de Chile 2026–2027 y el 31 de diciembre bancario (readme §3, RN-05).
-- Van en la migración (no en db/seed) porque son datos de referencia reales: sin ellos, con cualquier perfil,
-- todos los días serían hábiles. Se excluyen los feriados regionales (LBTR es nacional).
-- Traslados: ley 19.668 (San Pedro y San Pablo, Encuentro de Dos Mundos al lunes más cercano),
-- ley 20.299 (Iglesias Evangélicas), ley 21.357 (Pueblos Indígenas: día del solsticio de invierno).
-- 17 de septiembre: feriado adicional de Fiestas Patrias en 2026 y 2027 (decisión de Marco al revisar el PR de HU-11).
-- Feriados de años nuevos → nueva migración.

CREATE TABLE feriado (
    fecha          date         PRIMARY KEY,
    descripcion    varchar(120) NOT NULL,
    tipo           varchar(10)  NOT NULL CHECK (tipo IN ('CIVIL', 'RELIGIOSO', 'BANCARIO')),
    irrenunciable  boolean      NOT NULL DEFAULT false
);

INSERT INTO feriado (fecha, descripcion, tipo, irrenunciable) VALUES
    -- 2026
    ('2026-01-01', 'Año Nuevo',                                      'CIVIL',     true),
    ('2026-04-03', 'Viernes Santo',                                  'RELIGIOSO', false),
    ('2026-04-04', 'Sábado Santo',                                   'RELIGIOSO', false),
    ('2026-05-01', 'Día Nacional del Trabajo',                       'CIVIL',     true),
    ('2026-05-21', 'Día de las Glorias Navales',                     'CIVIL',     false),
    ('2026-06-21', 'Día Nacional de los Pueblos Indígenas',          'CIVIL',     false),
    ('2026-06-29', 'San Pedro y San Pablo',                          'RELIGIOSO', false),
    ('2026-07-16', 'Virgen del Carmen',                              'RELIGIOSO', false),
    ('2026-08-15', 'Asunción de la Virgen',                          'RELIGIOSO', false),
    ('2026-09-17', 'Fiestas Patrias (feriado adicional)',            'CIVIL',     false),
    ('2026-09-18', 'Independencia Nacional',                         'CIVIL',     true),
    ('2026-09-19', 'Día de las Glorias del Ejército',                'CIVIL',     true),
    ('2026-10-12', 'Encuentro de Dos Mundos',                        'CIVIL',     false),
    ('2026-10-31', 'Día de las Iglesias Evangélicas y Protestantes', 'RELIGIOSO', false),
    ('2026-11-01', 'Día de Todos los Santos',                        'RELIGIOSO', false),
    ('2026-12-08', 'Inmaculada Concepción',                          'RELIGIOSO', false),
    ('2026-12-25', 'Navidad',                                        'RELIGIOSO', true),
    ('2026-12-31', 'Feriado bancario de fin de año',                 'BANCARIO',  false),
    -- 2027
    ('2027-01-01', 'Año Nuevo',                                      'CIVIL',     true),
    ('2027-03-26', 'Viernes Santo',                                  'RELIGIOSO', false),
    ('2027-03-27', 'Sábado Santo',                                   'RELIGIOSO', false),
    ('2027-05-01', 'Día Nacional del Trabajo',                       'CIVIL',     true),
    ('2027-05-21', 'Día de las Glorias Navales',                     'CIVIL',     false),
    ('2027-06-21', 'Día Nacional de los Pueblos Indígenas',          'CIVIL',     false),
    ('2027-06-28', 'San Pedro y San Pablo',                          'RELIGIOSO', false),
    ('2027-07-16', 'Virgen del Carmen',                              'RELIGIOSO', false),
    ('2027-08-15', 'Asunción de la Virgen',                          'RELIGIOSO', false),
    ('2027-09-17', 'Fiestas Patrias (feriado adicional)',            'CIVIL',     false),
    ('2027-09-18', 'Independencia Nacional',                         'CIVIL',     true),
    ('2027-09-19', 'Día de las Glorias del Ejército',                'CIVIL',     true),
    ('2027-10-11', 'Encuentro de Dos Mundos',                        'CIVIL',     false),
    ('2027-10-31', 'Día de las Iglesias Evangélicas y Protestantes', 'RELIGIOSO', false),
    ('2027-11-01', 'Día de Todos los Santos',                        'RELIGIOSO', false),
    ('2027-12-08', 'Inmaculada Concepción',                          'RELIGIOSO', false),
    ('2027-12-25', 'Navidad',                                        'RELIGIOSO', true),
    ('2027-12-31', 'Feriado bancario de fin de año',                 'BANCARIO',  false);
