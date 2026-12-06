-- Demo disputes for the notifications seeded by notificacao-service V4 (ids 101-103).
-- notificacao_id and proprietario_id match notificacao-service V4 by convention; there is no cross-DB FK.
-- Relative timestamps keep the data_envio after the notification's data_registro whenever the stack is first started.
INSERT INTO contestacao (id, notificacao_id, proprietario_id, texto, data_envio, status, justificativa, data_analise) VALUES
 (1, 101, 4, 'O evento foi autorizado verbalmente pelo síndico e terminou antes das 22h.', now() - interval '2 days', 'AGUARDANDO_ANALISE', NULL, NULL),
 (2, 102, 2, 'Havia uma festa autorizada pela administração naquele dia.', now() - interval '6 days', 'ACEITA', 'Autorização localizada nos registros da portaria.', now() - interval '5 days'),
 (3, 103, 3, 'O lixo foi deixado por prestadores de serviço, não por mim.', now() - interval '4 days', 'REJEITADA', 'As câmeras registraram o descarte pela unidade 201.', now() - interval '3 days');

-- MAX(id), never a literal: the identity sequence continues after the seeded ids.
SELECT setval(pg_get_serial_sequence('contestacao', 'id'), (SELECT MAX(id) FROM contestacao));
