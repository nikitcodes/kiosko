-- Datos de ejemplo. Los mismos SKU existen en inventory_db (V2__seed_stock.sql de inventory-service).
-- gen_random_uuid() viene incluido en PostgreSQL 13+.
INSERT INTO products (id, sku, name, description, price, currency, active, created_at, updated_at) VALUES
 (gen_random_uuid(), 'KIO-CAFE-001',  'Café de Chanchamayo 500 g',   'Café tostado en grano, altura 1600 m.',          32.90, 'PEN', TRUE, now(), now()),
 (gen_random_uuid(), 'KIO-CHOC-002',  'Chocolate 70% cacao',         'Tableta de 100 g con cacao del Cusco.',          12.50, 'PEN', TRUE, now(), now()),
 (gen_random_uuid(), 'KIO-QUIN-003',  'Quinua orgánica 1 kg',        'Quinua blanca de Puno.',                         18.00, 'PEN', TRUE, now(), now()),
 (gen_random_uuid(), 'KIO-PISCO-004', 'Pisco quebranta 750 ml',      'Pisco puro de Ica.',                             59.90, 'PEN', TRUE, now(), now()),
 (gen_random_uuid(), 'KIO-ALPA-005',  'Chompa de alpaca',            'Tejida a mano. (Sin stock: sirve para probar el rechazo de stock.)', 249.00, 'PEN', TRUE, now(), now()),
 (gen_random_uuid(), 'KIO-AUDI-006',  'Audífonos inalámbricos',      'Bluetooth 5.3, 30 h de batería.',               189.00, 'PEN', TRUE, now(), now()),
 (gen_random_uuid(), 'KIO-LAPT-007',  'Laptop 14 pulgadas',          '16 GB RAM, 512 GB SSD. (2 o más superan el límite de pago: sirve para probar el fallo de pago.)', 3599.00, 'PEN', TRUE, now(), now()),
 (gen_random_uuid(), 'KIO-MOCH-008',  'Mochila urbana',              'Impermeable, compartimento para laptop.',       129.90, 'PEN', TRUE, now(), now());
