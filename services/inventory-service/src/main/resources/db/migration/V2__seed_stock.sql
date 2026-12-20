-- Stock inicial (mismos SKU que catalog-service). KIO-ALPA-005 en 0 para probar "stock insuficiente".
INSERT INTO stock_items (sku, available, reserved, updated_at) VALUES
 ('KIO-CAFE-001',  100, 0, now()),
 ('KIO-CHOC-002',  200, 0, now()),
 ('KIO-QUIN-003',   80, 0, now()),
 ('KIO-PISCO-004',  25, 0, now()),
 ('KIO-ALPA-005',    0, 0, now()),
 ('KIO-AUDI-006',   30, 0, now()),
 ('KIO-LAPT-007',   10, 0, now()),
 ('KIO-MOCH-008',   40, 0, now());
