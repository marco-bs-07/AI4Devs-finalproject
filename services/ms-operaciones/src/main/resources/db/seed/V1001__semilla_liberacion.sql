-- Semilla de demo de la liberación (HU-05, decisión 4). Solo perfiles local/demo; con out-of-order (ADR-0004).
-- 4 operaciones FIRMADAS de Inversiones Los Robles, una por cuenta de escenario del core (readme §1.4), registradas
-- por Ana y firmadas por Bruno (Gerencia General, individual, límite $50M):
--   0011223344 $30M → cargo OK · 0011223345 $10M → saldo insuficiente · 0011223346 $20M → cuenta bloqueada ·
--   0011223347 $25M → timeout del core (reversa).
-- La fecha de curse es la del día en que se aplica la semilla si es hábil, o el próximo día hábil. Los resultados del
-- core solo se ven el mismo día antes de las 16:00 (S6): `docker compose down -v` las regenera.

-- Feriados copiados de ms-feriados (V2__feriados.sql), igual que en V1000.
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
    FROM hoy, generate_series(hoy.fecha, hoy.fecha + 15, interval '1 day') AS d
    WHERE extract(isodow FROM d) < 6
      AND d::date NOT IN (SELECT fecha FROM feriados)
)
SELECT v.id::uuid, 'e0000000-0000-4000-8000-000000000001'::uuid, '76123456-0', v.cuenta_cargo, v.rut, v.nombre, v.banco,
       v.banco_nombre, v.cuenta, v.monto, 'CLP', f.fecha, v.glosa, 'FIRMADA', 'SIN_CARGO', 'Gerencia General',
       'a0000000-0000-4000-8000-000000000001'::uuid, now(), now(), 1
FROM fecha_curse f,
     (VALUES
        ('0e000000-0000-4000-8000-000000000001', '0011223344', '77111222-6', 'Transportes Biobío SpA', '103',
         'Banco Valle Central', '112233446', 30000000, 'Liberación: cargo OK'),
        ('0e000000-0000-4000-8000-000000000002', '0011223345', '78222333-K', 'Constructora Maule Ltda.', '104',
         'Banco Litoral', '556677880', 10000000, 'Liberación: saldo insuficiente'),
        ('0e000000-0000-4000-8000-000000000003', '0011223346', '76543210-3', 'Servicios Andes SpA', '102',
         'Banco Cordillera', '987654320', 20000000, 'Liberación: cuenta bloqueada'),
        ('0e000000-0000-4000-8000-000000000004', '0011223347', '96555444-0', 'Inmobiliaria Austral S.A.', '106',
         'Banco Andino', '443322111', 25000000, 'Liberación: timeout del core')
     ) AS v (id, cuenta_cargo, rut, nombre, banco, banco_nombre, cuenta, monto, glosa);

-- La firma de Bruno completa cada una con Gerencia General
INSERT INTO firma (id, operacion_id, usuario_id, rut_firmante, resultado, grupo_completado, firmado_en)
SELECT ('0e100000-0000-4000-8000-00000000000' || n)::uuid, ('0e000000-0000-4000-8000-00000000000' || n)::uuid,
       'a0000000-0000-4000-8000-000000000002'::uuid, '13579246-2', 'COMPLETA', 'Gerencia General', now()
FROM generate_series(1, 4) AS n;

INSERT INTO historial_estado (id, operacion_id, estado_anterior, estado_nuevo, evento, usuario_id, detalle, ocurrido_en)
SELECT ('0e200000-0000-4000-8000-00000000000' || n)::uuid, ('0e000000-0000-4000-8000-00000000000' || n)::uuid,
       NULL, 'REGISTRADA', 'REGISTRO', 'a0000000-0000-4000-8000-000000000001'::uuid, NULL, now()
FROM generate_series(1, 4) AS n
UNION ALL
SELECT ('0e200000-0000-4000-8000-00000000001' || n)::uuid, ('0e000000-0000-4000-8000-00000000000' || n)::uuid,
       'REGISTRADA', 'FIRMADA', 'FIRMA', 'a0000000-0000-4000-8000-000000000002'::uuid, 'Grupo Gerencia General', now()
FROM generate_series(1, 4) AS n;
