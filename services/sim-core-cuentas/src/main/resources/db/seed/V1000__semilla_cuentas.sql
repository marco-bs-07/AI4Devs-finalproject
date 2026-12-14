-- Cuentas de demo (readme §1.4). Solo perfiles local/demo.
-- 0011223345: saldo insuficiente para montos de alto valor · 0011223346: bloqueada · 0011223347: simula timeout.
-- La bloqueada y la de timeout tienen saldo de sobra: sus escenarios nunca fallan por saldo (spec HU-12a).

INSERT INTO cuenta (numero, rut_titular, moneda, saldo, estado, simular_timeout) VALUES
    ('0011223344', '76123456-0', 'CLP', 2000000000, 'ACTIVA',    false),
    ('0011223345', '76123456-0', 'CLP',    1000000, 'ACTIVA',    false),
    ('0011223346', '76123456-0', 'CLP',  500000000, 'BLOQUEADA', false),
    ('0011223347', '76123456-0', 'CLP',  500000000, 'ACTIVA',    true),
    ('0022334455', '77654321-7', 'CLP',  300000000, 'ACTIVA',    false);
