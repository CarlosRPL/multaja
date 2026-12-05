-- Demo seed. Plaintext passwords (documented in the README): admin123 for the admin, 123456 for the owners.
INSERT INTO usuario (id, nome, email, senha_hash, perfil) VALUES
 (1, 'Administrador',  'admin@multaja.com',  '$2a$10$ZtN4dP9oFiUsT06qpvwy6.wUtggXLsVaDvuMpftWXvI43w.6JwRxe', 'ADMIN'),
 (2, 'João Silva',     'joao@multaja.com',   '$2a$10$bYLTHnyRsnXIp/RdYwlkc.WrEJHrXn7GQ8qKh3KlO1mv1dTabZqny', 'PROPRIETARIO'),
 (3, 'Maria Souza',    'maria@multaja.com',  '$2a$10$bYLTHnyRsnXIp/RdYwlkc.WrEJHrXn7GQ8qKh3KlO1mv1dTabZqny', 'PROPRIETARIO'),
 (4, 'Carlos Pereira', 'carlos@multaja.com', '$2a$10$bYLTHnyRsnXIp/RdYwlkc.WrEJHrXn7GQ8qKh3KlO1mv1dTabZqny', 'PROPRIETARIO');
INSERT INTO unidade (id, codigo, proprietario_id) VALUES
 (1, 'Apto 101', 2), (2, 'Apto 102', 2), (3, 'Apto 201', 3), (4, 'Apto 202', 3), (5, 'Apto 301', 4), (6, 'Apto 302', 4);
SELECT setval(pg_get_serial_sequence('usuario', 'id'), 4);
SELECT setval(pg_get_serial_sequence('unidade', 'id'), 6);
