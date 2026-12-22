INSERT INTO refund_rule (scene, hours_before_start, fee_rate, min_fee, max_fee, enabled, version)
SELECT 'STANDARD', 24, 0.0000, 0.00, 0.00, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM refund_rule WHERE scene = 'STANDARD' AND hours_before_start = 24);

INSERT INTO refund_rule (scene, hours_before_start, fee_rate, min_fee, max_fee, enabled, version)
SELECT 'STANDARD', 2, 0.1000, 0.00, 100.00, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM refund_rule WHERE scene = 'STANDARD' AND hours_before_start = 2);

INSERT INTO refund_rule (scene, hours_before_start, fee_rate, min_fee, max_fee, enabled, version)
SELECT 'STANDARD', 0, 0.3000, 0.00, 100.00, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM refund_rule WHERE scene = 'STANDARD' AND hours_before_start = 0);
