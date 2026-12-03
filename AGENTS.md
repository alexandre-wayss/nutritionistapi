# Instruções para agentes de IA

## Objetivo e escopo

- Leia [REQUISITOS.md](REQUISITOS.md) e a tarefa atual antes de editar. Use os IDs de requisito para delimitar o trabalho e demonstrar a entrega.
- Implemente em Java com Spring Boot. Comece pela etapa 0 em um repositório vazio. Divida funcionalidades novas em tarefas que possam ser executadas e revisadas separadamente.
- Explique decisões e comandos em português direto. O responsável pelo projeto está aprendendo programação. Diga como executar e verificar cada entrega.
- Avance com decisões técnicas reversíveis e registre as premissas. Peça uma decisão quando a resposta alterar regras clínicas, papéis de acesso, tratamento de dados, arquitetura de difícil reversão ou o escopo solicitado.

## Arquitetura e código

- Organize o monólito por domínio, por exemplo `identity`, `patient`, `record` e `diet`. Comece pelos módulos que a tarefa usa.
- Controllers lidam com HTTP e validação de entrada. Serviços aplicam regras de negócio e delimitam transações. Repositórios cuidam do acesso ao banco. Use DTOs explícitos no contrato público.
- Nomeie classes, métodos e campos em inglês. Prefira nomes descritivos, funções curtas e fluxo de controle direto. Adicione comentários para decisões que o código sozinho não explica.
- Reutilize a lógica existente. Introduza abstrações quando houver necessidade concreta e mantenha as dependências justificadas.
- Use migrações Flyway incrementais. Ao mudar um esquema existente, acrescente uma migração e verifique o caminho de atualização. Defina no banco as restrições que sustentam regras como unicidade e vínculo entre recursos.
- Prefira tipos de data e hora explícitos e valores decimais para quantidades e medidas. Verifique transações e concorrência em publicação de plano, alterações clínicas e agendamento.

## Segurança e privacidade

- Trabalhe exclusivamente com dados fictícios. Proteja segredos e dados de pacientes contra exposição em prompts, código, fixtures, testes, commits, logs e capturas de tela.
- Use Spring Security e o provedor de identidade para autenticação. Valide OAuth/OIDC com bibliotecas mantidas. Use configuração de produção e de desenvolvimento distintas, com autenticação também no fluxo local.
- A autorização deve validar operação, consultório e recurso. Filtre consultas pelo contexto autorizado e verifique vínculos em recursos aninhados, relatórios e arquivos. Teste com usuários de consultórios diferentes.
- Derive consultório autorizado e autoria no servidor. O cliente não define esses valores por um campo de entrada. Mantenha os acessos negados por padrão.
- Valide dados na entrada, use SQL parametrizado e retorne erros sem informações internas. Cada evento de auditoria precisa identificar a ação e o recurso sem expor dados clínicos ou credenciais.
- Peça autorização antes de publicar, usar dados reais, executar migração destrutiva ou operar em produção. Use apenas ambientes de desenvolvimento e teste para verificações locais.

## Contrato e documentação

- Atualize OpenAPI e exemplos quando incluir ou alterar um endpoint. Documente permissões, parâmetros, formatos, estados do fluxo e erros relevantes.
- Mantenha o README suficiente para alguém abrir o terminal na pasta do projeto, entender os pré-requisitos, subir o ambiente, obter uma credencial de teste e executar uma chamada.
- Registre o procedimento para executar os testes, as portas locais e as variáveis de ambiente. Use valores fictícios nos exemplos e registre decisões que afetam versões do contrato ou implantação.
- Preserve o comportamento dos consumidores atuais. Quando uma mudança incompatível for necessária, documente a migração do contrato e o impacto no front-end.

## Verificação e entrega

1. Identifique os requisitos envolvidos, as premissas e os critérios de aceite.
2. Implemente a menor fatia que possa ser verificada. Faça a migração, o código e a documentação da mesma funcionalidade juntos.
3. Teste o caminho válido e os principais casos de erro. Para controle de acesso, cubra ausência de credencial, permissão insuficiente e acesso a outro consultório. Para persistência e concorrência, use PostgreSQL nos testes de integração.
4. Execute `./mvnw verify` ou `mvnw.cmd verify` no Windows assim que o Wrapper existir. Verifique a API pelo caminho normal de execução sempre que a mudança depender da configuração.
5. Ao concluir, informe o que foi entregue, o comando para reproduzir, o resultado dos testes e o que ficar bloqueado ou sem verificação. Registre falhas com o motivo e os passos de reprodução.

## Primeira tarefa sugerida

> Leia `AGENTS.md` e `REQUISITOS.md`. Execute somente a tarefa 1 da seção “Ambiente e ordem de execução”. Prepare o projeto Spring Boot com Maven Wrapper, PostgreSQL local com Docker Compose, Flyway, endpoint de saúde e README para iniciante. Registre as versões escolhidas, adicione o OpenAPI inicial e valide os comandos. Pare ao concluir essa tarefa. A integração de autenticação e os módulos clínicos ficam em tarefas próprias.
