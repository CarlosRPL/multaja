-- Phase 3 demo seed: one CONTESTADA and two ENCERRADA notifications, so every status is represented.
-- V1-V3 are already applied on existing volumes: never edit them (or this file once applied).
-- Ids 101-103 are a reserved block: dev volumes already hold smoke-test ids above 5 (V3 only seeds 1-5).
-- contestacao-service V3 references these ids by convention (owner ids must match the snapshot below); no cross-DB FK.
-- Relative dates are right on the volume's first start (seeds run once per volume); reset the demo with
-- `docker compose down -v`. The ENCERRADA rows being 5-7 days old is irrelevant to the deadline: status wins.
-- Row 5 of V3 (8 days old, PENDENTE) stays the expired-deadline example.
INSERT INTO notificacao
    (id, unidade_id, unidade_codigo, proprietario_id, tipo_infracao_id, descricao, data_ocorrencia, data_registro, status)
VALUES
 (101, 6, 'Apto 302', 4, 6, 'Uso da churrasqueira do salão de festas sem reserva prévia.', current_date - 5, now() - interval '3 days', 'CONTESTADA'),
 (102, 1, 'Apto 101', 2, 1, 'Música alta durante a madrugada de sábado.',                 current_date - 8, now() - interval '7 days', 'ENCERRADA'),
 (103, 3, 'Apto 201', 3, 3, 'Sacos de lixo deixados na escada de emergência.',             current_date - 7, now() - interval '5 days', 'ENCERRADA');
-- MAX, never a literal: the sequence must never move backwards on a volume that already holds higher ids.
SELECT setval(pg_get_serial_sequence('notificacao', 'id'), (SELECT MAX(id) FROM notificacao));
