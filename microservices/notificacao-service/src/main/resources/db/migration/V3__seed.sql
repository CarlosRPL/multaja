-- Demo seed. Ids 1-5 reference the usuario-service seed by convention (users 2/3/4, units 1-6); no cross-DB FKs.
-- Relative dates so "within deadline" / "expired" examples are right on first start (seeds run once per volume;
-- reset the demo with `docker compose down -v`). Row 5 (8 days old) is the expired-deadline example.
INSERT INTO notificacao
    (id, unidade_id, unidade_codigo, proprietario_id, tipo_infracao_id, descricao, data_ocorrencia, data_registro, status)
VALUES
 (1, 1, 'Apto 101', 2, 1, 'Som alto após as 22h, com reclamações de vizinhos.',      current_date - 3, now() - interval '2 days',            'PENDENTE'),
 (2, 2, 'Apto 102', 2, 2, 'Cachorro solto no playground sem coleira.',               current_date - 3, now() - interval '1 day 3 hours',     'PENDENTE'),
 (3, 3, 'Apto 201', 3, 3, 'Sacos de lixo deixados no corredor do 2º andar.',         current_date - 4, now() - interval '3 days',            'PENDENTE'),
 (4, 5, 'Apto 301', 4, 4, 'Carro na vaga de visitantes por mais de 24 horas.',       current_date - 2, now() - interval '1 day',             'PENDENTE'),
 (5, 4, 'Apto 202', 3, 5, 'Obra com furadeira no domingo às 8h.',                    current_date - 9, now() - interval '8 days',            'PENDENTE');
SELECT setval(pg_get_serial_sequence('notificacao', 'id'), 5);
