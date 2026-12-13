-- Datos semilla de demo (readme §1.4). Solo perfiles local/demo. Contraseña de todos: Austral2026!
-- Hash bcrypt coste 12 precalculado. Identificadores fijos para que las demás semillas puedan referenciarlos.

INSERT INTO empresa (id, rut, razon_social) VALUES
    ('e0000000-0000-4000-8000-000000000001', '76123456-0', 'Inversiones Los Robles SpA'),
    ('e0000000-0000-4000-8000-000000000002', '77654321-7', 'Comercial Pacífico Ltda.');

INSERT INTO usuario (id, rut, nombre, email, password_hash) VALUES
    ('a0000000-0000-4000-8000-000000000001', '12345678-5', 'Ana Delegada',    'ana.delegada@losrobles.example',    '$2a$12$XegeD78TYsu4LyOQZnaD1e/SHLEYRytJWAxMw0boA6US16i3I8xyi'),
    ('a0000000-0000-4000-8000-000000000002', '13579246-2', 'Bruno Apoderado', 'bruno.apoderado@losrobles.example', '$2a$12$XegeD78TYsu4LyOQZnaD1e/SHLEYRytJWAxMw0boA6US16i3I8xyi'),
    ('a0000000-0000-4000-8000-000000000003', '15975346-8', 'Carla Apoderada', 'carla.apoderada@losrobles.example', '$2a$12$XegeD78TYsu4LyOQZnaD1e/SHLEYRytJWAxMw0boA6US16i3I8xyi'),
    ('a0000000-0000-4000-8000-000000000004', '16482937-5', 'Diego Apoderado', 'diego.apoderado@losrobles.example', '$2a$12$XegeD78TYsu4LyOQZnaD1e/SHLEYRytJWAxMw0boA6US16i3I8xyi'),
    ('a0000000-0000-4000-8000-000000000005', '18765432-7', 'Elena Apoderada', 'elena.apoderada@losrobles.example', '$2a$12$XegeD78TYsu4LyOQZnaD1e/SHLEYRytJWAxMw0boA6US16i3I8xyi'),
    ('a0000000-0000-4000-8000-000000000006', '9876543-3',  'Felipe Sinpoder', 'felipe.sinpoder@losrobles.example', '$2a$12$XegeD78TYsu4LyOQZnaD1e/SHLEYRytJWAxMw0boA6US16i3I8xyi');

-- Relación usuario-empresa con su tipo (ue = usuario_empresa)
INSERT INTO usuario_empresa (id, usuario_id, empresa_id, tipo) VALUES
    ('b0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000001', 'e0000000-0000-4000-8000-000000000001', 'DELEGADO'),
    ('b0000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000002', 'e0000000-0000-4000-8000-000000000001', 'APODERADO'),
    ('b0000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000003', 'e0000000-0000-4000-8000-000000000001', 'APODERADO'),
    ('b0000000-0000-4000-8000-000000000004', 'a0000000-0000-4000-8000-000000000004', 'e0000000-0000-4000-8000-000000000001', 'APODERADO'),
    ('b0000000-0000-4000-8000-000000000005', 'a0000000-0000-4000-8000-000000000005', 'e0000000-0000-4000-8000-000000000001', 'APODERADO'),
    ('b0000000-0000-4000-8000-000000000006', 'a0000000-0000-4000-8000-000000000005', 'e0000000-0000-4000-8000-000000000002', 'DELEGADO'),
    ('b0000000-0000-4000-8000-000000000007', 'a0000000-0000-4000-8000-000000000006', 'e0000000-0000-4000-8000-000000000001', 'APODERADO');

INSERT INTO usuario_empresa_funcionalidad (usuario_empresa_id, funcionalidad_codigo) VALUES
    -- Ana (Los Robles, delegada)
    ('b0000000-0000-4000-8000-000000000001', 'REGISTRAR'),
    ('b0000000-0000-4000-8000-000000000001', 'LIBERAR'),
    ('b0000000-0000-4000-8000-000000000001', 'CONSULTAR'),
    ('b0000000-0000-4000-8000-000000000001', 'ANULAR'),
    -- Bruno (Los Robles, apoderado)
    ('b0000000-0000-4000-8000-000000000002', 'FIRMAR'),
    ('b0000000-0000-4000-8000-000000000002', 'CONSULTAR'),
    -- Carla (Los Robles, apoderada)
    ('b0000000-0000-4000-8000-000000000003', 'FIRMAR'),
    ('b0000000-0000-4000-8000-000000000003', 'LIBERAR'),
    ('b0000000-0000-4000-8000-000000000003', 'CONSULTAR'),
    -- Diego (Los Robles, apoderado)
    ('b0000000-0000-4000-8000-000000000004', 'FIRMAR'),
    ('b0000000-0000-4000-8000-000000000004', 'CONSULTAR'),
    -- Elena (Los Robles, apoderada: FIRMAR · Comercial Pacífico, delegada: REGISTRAR y CONSULTAR)
    ('b0000000-0000-4000-8000-000000000005', 'FIRMAR'),
    ('b0000000-0000-4000-8000-000000000006', 'REGISTRAR'),
    ('b0000000-0000-4000-8000-000000000006', 'CONSULTAR'),
    -- Felipe (Los Robles, apoderado sin poderes en las cuentas)
    ('b0000000-0000-4000-8000-000000000007', 'FIRMAR'),
    ('b0000000-0000-4000-8000-000000000007', 'CONSULTAR');
