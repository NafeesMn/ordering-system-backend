INSERT INTO categories (public_id, name, description, status) VALUES
    ('11111111-1111-1111-1111-111111111111', 'Coffee', 'Freshly brewed coffee drinks', 'ACTIVE'),
    ('22222222-2222-2222-2222-222222222222', 'Bakery', 'Baked fresh every day', 'ACTIVE');

INSERT INTO products (public_id, category_id, name, description, price, image_url, status)
SELECT 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1', id, 'Flat White',
       'Double espresso with silky steamed milk.', 12.50,
       'https://images.unsplash.com/photo-1577968897966-3d4325b36b61?auto=format&fit=crop&w=900&q=80', 'ACTIVE'
FROM categories WHERE name = 'Coffee';

INSERT INTO products (public_id, category_id, name, description, price, image_url, status)
SELECT 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa2', id, 'Cold Brew',
       'Slow-steeped coffee served chilled.', 14.00,
       'https://images.unsplash.com/photo-1517701550927-30cf4ba1dba5?auto=format&fit=crop&w=900&q=80', 'ACTIVE'
FROM categories WHERE name = 'Coffee';

INSERT INTO products (public_id, category_id, name, description, price, image_url, status)
SELECT 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa3', id, 'Butter Croissant',
       'Flaky, all-butter pastry baked until golden.', 8.50,
       'https://images.unsplash.com/photo-1555507036-ab1f4038808a?auto=format&fit=crop&w=900&q=80', 'ACTIVE'
FROM categories WHERE name = 'Bakery';

INSERT INTO inventory (product_id, quantity)
SELECT id, CASE name WHEN 'Flat White' THEN 40 WHEN 'Cold Brew' THEN 24 ELSE 18 END
FROM products;
