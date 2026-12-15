-- Grupos de poderes de demo (readme §1.4 y Gherkin de HU-04). Solo perfiles local/demo.
-- Decisiones de la puerta 1 de HU-12b: los mismos 3 grupos en las 4 cuentas de Los Robles (HU-05 necesita firmar
-- en las cuentas de saldo insuficiente, bloqueada y timeout). Comercial Pacífico (0022334455) no tiene apoderados:
-- sin grupos. Felipe Sinpoder (9876543-3) no está en ningún grupo.
-- UUID: 0000000g-0000-4000-8000-00<cuenta>, con g = 1 Gerencia General, 2 Directorio, 3 Jefatura.

INSERT INTO grupo_poder (id, cuenta, rut_empresa, nombre, tipo, monto_limite, vigente) VALUES
    ('00000001-0000-4000-8000-000011223344', '0011223344', '76123456-0', 'Gerencia General', 'INDIVIDUAL', 50000000, true),
    ('00000002-0000-4000-8000-000011223344', '0011223344', '76123456-0', 'Directorio', 'CONJUNTO', 500000000, true),
    ('00000003-0000-4000-8000-000011223344', '0011223344', '76123456-0', 'Jefatura', 'INDIVIDUAL', 5000000, true),
    ('00000001-0000-4000-8000-000011223345', '0011223345', '76123456-0', 'Gerencia General', 'INDIVIDUAL', 50000000, true),
    ('00000002-0000-4000-8000-000011223345', '0011223345', '76123456-0', 'Directorio', 'CONJUNTO', 500000000, true),
    ('00000003-0000-4000-8000-000011223345', '0011223345', '76123456-0', 'Jefatura', 'INDIVIDUAL', 5000000, true),
    ('00000001-0000-4000-8000-000011223346', '0011223346', '76123456-0', 'Gerencia General', 'INDIVIDUAL', 50000000, true),
    ('00000002-0000-4000-8000-000011223346', '0011223346', '76123456-0', 'Directorio', 'CONJUNTO', 500000000, true),
    ('00000003-0000-4000-8000-000011223346', '0011223346', '76123456-0', 'Jefatura', 'INDIVIDUAL', 5000000, true),
    ('00000001-0000-4000-8000-000011223347', '0011223347', '76123456-0', 'Gerencia General', 'INDIVIDUAL', 50000000, true),
    ('00000002-0000-4000-8000-000011223347', '0011223347', '76123456-0', 'Directorio', 'CONJUNTO', 500000000, true),
    ('00000003-0000-4000-8000-000011223347', '0011223347', '76123456-0', 'Jefatura', 'INDIVIDUAL', 5000000, true);

INSERT INTO grupo_miembro (grupo_id, rut_apoderado, nombre) VALUES
    ('00000001-0000-4000-8000-000011223344', '13579246-2', 'Bruno Apoderado'),
    ('00000002-0000-4000-8000-000011223344', '15975346-8', 'Carla Apoderada'),
    ('00000002-0000-4000-8000-000011223344', '16482937-5', 'Diego Apoderado'),
    ('00000003-0000-4000-8000-000011223344', '18765432-7', 'Elena Apoderada'),
    ('00000001-0000-4000-8000-000011223345', '13579246-2', 'Bruno Apoderado'),
    ('00000002-0000-4000-8000-000011223345', '15975346-8', 'Carla Apoderada'),
    ('00000002-0000-4000-8000-000011223345', '16482937-5', 'Diego Apoderado'),
    ('00000003-0000-4000-8000-000011223345', '18765432-7', 'Elena Apoderada'),
    ('00000001-0000-4000-8000-000011223346', '13579246-2', 'Bruno Apoderado'),
    ('00000002-0000-4000-8000-000011223346', '15975346-8', 'Carla Apoderada'),
    ('00000002-0000-4000-8000-000011223346', '16482937-5', 'Diego Apoderado'),
    ('00000003-0000-4000-8000-000011223346', '18765432-7', 'Elena Apoderada'),
    ('00000001-0000-4000-8000-000011223347', '13579246-2', 'Bruno Apoderado'),
    ('00000002-0000-4000-8000-000011223347', '15975346-8', 'Carla Apoderada'),
    ('00000002-0000-4000-8000-000011223347', '16482937-5', 'Diego Apoderado'),
    ('00000003-0000-4000-8000-000011223347', '18765432-7', 'Elena Apoderada');
