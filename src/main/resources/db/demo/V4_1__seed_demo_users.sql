INSERT INTO users (public_id, email, password_hash, name, status)
VALUES
    ('20000000-0000-0000-0000-000000000001', 'customer@example.com', '$2a$12$aE6iaEN22Lp8vtTMBcExaurTgsQBjeygkYjuSJ2HJtCYTojQdxdnu', 'Demo Customer', 'ACTIVE'),
    ('20000000-0000-0000-0000-000000000002', 'admin@example.com', '$2a$12$aE6iaEN22Lp8vtTMBcExaurTgsQBjeygkYjuSJ2HJtCYTojQdxdnu', 'Demo Administrator', 'ACTIVE')
ON CONFLICT (email) DO NOTHING;

INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id
FROM users u
JOIN roles r ON r.name = 'ROLE_CUSTOMER'
WHERE u.email = 'customer@example.com'
ON CONFLICT DO NOTHING;

INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id
FROM users u
JOIN roles r ON r.name = 'ROLE_ADMIN'
WHERE u.email = 'admin@example.com'
ON CONFLICT DO NOTHING;
