-- DADOS FICTÍCIOS para desenvolvimento local (aplicado apenas no perfil "dev").
-- Os "subject" abaixo são os IDs fixos dos usuários em docker/keycloak/nutri-realm.json.
-- Migração repetível: roda de novo sempre que este arquivo mudar, por isso usa ON CONFLICT DO NOTHING.

INSERT INTO clinic (id, name) VALUES
    ('aaaaaaaa-0000-4000-8000-00000000000a', 'Consultório Exemplo A'),
    ('bbbbbbbb-0000-4000-8000-00000000000b', 'Consultório Exemplo B')
ON CONFLICT (id) DO NOTHING;

INSERT INTO app_user (id, issuer, subject, display_name) VALUES
    ('a0000000-0000-4000-8000-000000000001', 'http://localhost:8180/realms/nutri', '11111111-1111-4111-8111-111111111111', 'Ana Exemplo'),
    ('b0000000-0000-4000-8000-000000000002', 'http://localhost:8180/realms/nutri', '22222222-2222-4222-8222-222222222222', 'Bruno Exemplo'),
    ('c0000000-0000-4000-8000-000000000003', 'http://localhost:8180/realms/nutri', '33333333-3333-4333-8333-333333333333', 'Carla Exemplo'),
    ('d0000000-0000-4000-8000-000000000004', 'http://localhost:8180/realms/nutri', '44444444-4444-4444-8444-444444444444', 'Davi Exemplo')
ON CONFLICT (id) DO NOTHING;

-- Ana: nutricionista e administradora do consultório A (cenário de profissional único).
-- Bruno: nutricionista e administrador do consultório B.
-- Carla: só administradora do consultório A (sem acesso clínico).
-- Davi: nutricionista do consultório A com vínculo INATIVO.
INSERT INTO clinic_membership (id, clinic_id, user_id, status) VALUES
    ('a1000000-0000-4000-8000-000000000001', 'aaaaaaaa-0000-4000-8000-00000000000a', 'a0000000-0000-4000-8000-000000000001', 'ACTIVE'),
    ('b1000000-0000-4000-8000-000000000002', 'bbbbbbbb-0000-4000-8000-00000000000b', 'b0000000-0000-4000-8000-000000000002', 'ACTIVE'),
    ('c1000000-0000-4000-8000-000000000003', 'aaaaaaaa-0000-4000-8000-00000000000a', 'c0000000-0000-4000-8000-000000000003', 'ACTIVE'),
    ('d1000000-0000-4000-8000-000000000004', 'aaaaaaaa-0000-4000-8000-00000000000a', 'd0000000-0000-4000-8000-000000000004', 'INACTIVE')
ON CONFLICT (id) DO NOTHING;

INSERT INTO membership_role (membership_id, role) VALUES
    ('a1000000-0000-4000-8000-000000000001', 'NUTRITIONIST'),
    ('a1000000-0000-4000-8000-000000000001', 'CLINIC_ADMIN'),
    ('b1000000-0000-4000-8000-000000000002', 'NUTRITIONIST'),
    ('b1000000-0000-4000-8000-000000000002', 'CLINIC_ADMIN'),
    ('c1000000-0000-4000-8000-000000000003', 'CLINIC_ADMIN'),
    ('d1000000-0000-4000-8000-000000000004', 'NUTRITIONIST')
ON CONFLICT DO NOTHING;
