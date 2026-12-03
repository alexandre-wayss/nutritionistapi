-- Cria o usuário com privilégios mínimos que a aplicação usa em tempo de execução.
-- Ele só lê e grava dados; criar ou alterar tabelas é tarefa do Flyway (usuário nutri_owner).
-- Senha fictícia, exclusiva do ambiente local.
CREATE ROLE nutri_app LOGIN PASSWORD 'nutri_app_dev';
GRANT CONNECT ON DATABASE nutri TO nutri_app;
GRANT USAGE ON SCHEMA public TO nutri_app;

-- Tabelas e sequências criadas no futuro pelo nutri_owner já nascem com permissão de DML para nutri_app.
ALTER DEFAULT PRIVILEGES FOR ROLE nutri_owner IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO nutri_app;
ALTER DEFAULT PRIVILEGES FOR ROLE nutri_owner IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO nutri_app;
