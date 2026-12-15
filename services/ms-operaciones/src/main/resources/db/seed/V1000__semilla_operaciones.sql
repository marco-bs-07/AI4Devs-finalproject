-- Semilla de demo de ms-operaciones (HU-04, decisión 3). Solo perfiles local/demo (application-local/demo.yml).
-- 4 operaciones de Inversiones Los Robles en la cuenta 0011223344, registradas por Ana, para los escenarios de firma:
--   $10M REGISTRADA · $40M FIRMA_PARCIAL con la firma de Diego (Directorio) · $120M REGISTRADA · $800M REGISTRADA.
-- La fecha de curse es relativa al primer arranque: el primer día hábil estrictamente posterior a hoy en Chile (de lunes
-- a viernes y fuera de los feriados). Siendo mañana o después, se pueden firmar a cualquier hora del primer día.
-- Con el tiempo vencen y salen de la bandeja; `docker compose down -v` las regenera.

-- Los feriados son una copia de los de ms-feriados (V2__feriados.sql): ms-operaciones no lee ese schema.
-- Un solo INSERT con CTE: el usuario del servicio no puede crear tablas temporales (mínimo privilegio).
INSERT INTO operacion (id, empresa_id, rut_empresa, cuenta_cargo, rut_beneficiario, nombre_beneficiario,
                       banco_abono_codigo, banco_abono_nombre, cuenta_abono, monto, moneda, fecha_curse, glosa, estado,
                       estado_cargo, grupo_firma_completa, usuario_registro_id, creado_en, actualizado_en, version)
WITH feriados (fecha) AS (
    VALUES (DATE '2026-01-01'), (DATE '2026-04-03'), (DATE '2026-04-04'), (DATE '2026-05-01'), (DATE '2026-05-21'),
           (DATE '2026-06-21'), (DATE '2026-06-29'), (DATE '2026-07-16'), (DATE '2026-08-15'), (DATE '2026-09-17'),
           (DATE '2026-09-18'), (DATE '2026-09-19'), (DATE '2026-10-12'), (DATE '2026-10-31'), (DATE '2026-11-01'),
           (DATE '2026-12-08'), (DATE '2026-12-25'), (DATE '2026-12-31'),
           (DATE '2027-01-01'), (DATE '2027-03-26'), (DATE '2027-03-27'), (DATE '2027-05-01'), (DATE '2027-05-21'),
           (DATE '2027-06-21'), (DATE '2027-06-28'), (DATE '2027-07-16'), (DATE '2027-08-15'), (DATE '2027-09-17'),
           (DATE '2027-09-18'), (DATE '2027-09-19'), (DATE '2027-10-11'), (DATE '2027-10-31'), (DATE '2027-11-01'),
           (DATE '2027-12-08'), (DATE '2027-12-25'), (DATE '2027-12-31')
), hoy AS (
    SELECT (now() AT TIME ZONE 'America/Santiago')::date AS fecha
), fecha_curse AS (
    SELECT min(d)::date AS fecha
    FROM hoy, generate_series(hoy.fecha + 1, hoy.fecha + 15, interval '1 day') AS d
    WHERE extract(isodow FROM d) < 6
      AND d::date NOT IN (SELECT fecha FROM feriados)
)
SELECT v.id::uuid, 'e0000000-0000-4000-8000-000000000001', '76123456-0', '0011223344', v.rut, v.nombre, v.banco,
       v.banco_nombre, v.cuenta, v.monto, 'CLP', f.fecha, v.glosa, v.estado, 'SIN_CARGO', NULL,
       'a0000000-0000-4000-8000-000000000001', now(), now(), v.version
FROM fecha_curse f,
     (VALUES
        ('0f000000-0000-4000-8000-000000000001', '77111222-6', 'Transportes Biobío SpA',   '103', 'Banco Valle Central',
         '112233445', 10000000,  'Flete mensual',            'REGISTRADA',    0),
        ('0f000000-0000-4000-8000-000000000002', '78222333-K', 'Constructora Maule Ltda.', '104', 'Banco Litoral',
         '556677889', 40000000,  'Estado de pago 3',         'FIRMA_PARCIAL', 1),
        ('0f000000-0000-4000-8000-000000000003', '76543210-3', 'Servicios Andes SpA',      '102', 'Banco Cordillera',
         '987654321', 120000000, 'Pago proveedor',           'REGISTRADA',    0),
        ('0f000000-0000-4000-8000-000000000004', '96555444-0', 'Inmobiliaria Austral S.A.', '106', 'Banco Andino',
         '443322110', 800000000, 'Compra de terreno',        'REGISTRADA',    0)
     ) AS v (id, rut, nombre, banco, banco_nombre, cuenta, monto, glosa, estado, version);

-- La firma de Diego (grupo conjunto Directorio): le falta la de Carla
INSERT INTO firma (id, operacion_id, usuario_id, rut_firmante, resultado, grupo_completado, firmado_en)
VALUES ('0f100000-0000-4000-8000-000000000002', '0f000000-0000-4000-8000-000000000002',
        'a0000000-0000-4000-8000-000000000004', '16482937-5', 'PARCIAL', NULL, now());

INSERT INTO historial_estado (id, operacion_id, estado_anterior, estado_nuevo, evento, usuario_id, detalle, ocurrido_en)
VALUES
    ('0f200000-0000-4000-8000-000000000001', '0f000000-0000-4000-8000-000000000001', NULL, 'REGISTRADA', 'REGISTRO',
     'a0000000-0000-4000-8000-000000000001', NULL, now()),
    ('0f200000-0000-4000-8000-000000000002', '0f000000-0000-4000-8000-000000000002', NULL, 'REGISTRADA', 'REGISTRO',
     'a0000000-0000-4000-8000-000000000001', NULL, now()),
    ('0f200000-0000-4000-8000-000000000012', '0f000000-0000-4000-8000-000000000002', 'REGISTRADA', 'FIRMA_PARCIAL',
     'FIRMA', 'a0000000-0000-4000-8000-000000000004', NULL, now()),
    ('0f200000-0000-4000-8000-000000000003', '0f000000-0000-4000-8000-000000000003', NULL, 'REGISTRADA', 'REGISTRO',
     'a0000000-0000-4000-8000-000000000001', NULL, now()),
    ('0f200000-0000-4000-8000-000000000004', '0f000000-0000-4000-8000-000000000004', NULL, 'REGISTRADA', 'REGISTRO',
     'a0000000-0000-4000-8000-000000000001', NULL, now());
