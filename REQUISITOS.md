# Requisitos da API de gestão nutricional

**Objetivo.** Permitir que nutricionistas acompanhem pacientes do primeiro atendimento ao retorno, mantenham o prontuário e prescrevam planos alimentares com histórico. A entrega inicial é uma API REST em Java com Spring Boot, documentada para que um front-end possa ser criado depois.

**Premissas para começar.** Consultório no Brasil, atendimento inicial a adultos e um profissional por consultório. O modelo já deve isolar consultórios e permitir vínculos de usuários com eles. O núcleo clínico pode ser desenvolvido com dados fictícios enquanto as decisões de lançamento são validadas.

## Escopo por etapa

| Etapa | Entregas |
| --- | --- |
| 0 · Fundação | Build reproduzível, ambiente local, banco e migrações, autenticação, isolamento entre consultórios, primeira especificação OpenAPI e testes automatizados |
| 1 · Núcleo clínico | Cadastro de pacientes, consultas registradas no prontuário, anamnese, avaliações, planos alimentares versionados, acompanhamento da evolução e auditoria |
| 2 · Operação | Agenda com reagendamento e cancelamento, catálogo de alimentos e receitas, PDF da versão publicada e anexos privados |
| 3 · Expansão | Equipe, portal do paciente, lembretes, diário alimentar, relatórios e integrações financeiras |

O front-end fica para uma etapa futura. Os agentes de IA são ferramentas de desenvolvimento. Sugestões clínicas automatizadas e prescrição por IA ficam fora deste planejamento.

## Pessoas e permissões

| Pessoa | Acesso esperado |
| --- | --- |
| Nutricionista | Gerencia os pacientes sob sua responsabilidade, registra atendimento e publica planos alimentares. |
| Responsável pela administração do consultório | Gerencia usuários e configurações quando houver equipe. O acesso clínico depende de permissão profissional própria. |
| Recepção | Usa agenda e dados mínimos de contato quando o perfil de equipe for implementado. |
| Paciente | Quando houver portal, acessa apenas os próprios dados disponibilizados e os planos publicados para ele. |

A API deve identificar o usuário pelo provedor de identidade e confirmar seu vínculo ativo com o consultório a cada operação protegida. O servidor deriva o autor e valida a propriedade dos recursos. Um identificador recebido no JSON ou na URL jamais concede acesso. A mesma regra vale para consultas, listas, arquivos, exportações e operações em lote.

## Requisitos funcionais

IDs são referências para tarefas, testes e revisão.

| ID | Etapa | Requisito | Critério de aceite |
| --- | --- | --- | --- |
| RF-01 | 0 | Autenticar usuário com provedor de identidade e restringir o acesso pelo vínculo com o consultório. | Requisições sem credenciais válidas recebem 401. Usuário autenticado sem permissão para uma ação recebe 403. Um recurso de outro consultório responde como inexistente. Ao desativar o vínculo, as próximas operações são bloqueadas. |
| RF-02 | 1 | Cadastrar, consultar, listar, editar, arquivar e reativar pacientes. Exigir nome. Registrar data de nascimento e contatos quando necessários. Pesquisar por nome com paginação e filtro de status. | Arquivados saem da lista padrão e continuam disponíveis ao profissional autorizado para consulta histórica. Novo atendimento ou plano exige paciente ativo. Arquivamento jamais apaga o histórico. |
| RF-03 | 1 | Abrir um atendimento e registrar anamnese, objetivos, hábitos, restrições e alergias, observações, avaliação e conduta. | Cada atendimento pertence a um paciente e registra profissional e datas. O profissional pode editar o rascunho, finalizar e adicionar uma correção identificada e datada ao registro finalizado. O registro original fica preservado. |
| RF-04 | 1 | Registrar medidas e acompanhar evolução por data. Começar com peso em kg, altura e circunferências em cm e campos opcionais. | A série de cada medida traz data, unidade e valor. Valores ausentes são distintos de zero. Uma correção preserva histórico e autoria. A API fornece dados para futuro gráfico com período selecionável. |
| RF-05 | 1 | Montar rascunho de plano por paciente com título, orientações, refeições ordenadas, itens, porções, unidades e substituições opcionais. | Campos obrigatórios e quantidades são validados. O rascunho pode ser editado e só pode ser publicado por nutricionista autorizado. A publicação exige ao menos uma refeição com itens e registra autor e data. |
| RF-06 | 1 | Versionar publicações e exibir plano vigente e histórico. | Publicar uma revisão cria uma nova versão imutável. A versão anterior continua consultável. O banco garante no máximo uma versão vigente por paciente. Duas publicações concorrentes não geram duas versões vigentes. Uma falha intermediária não deixa o plano publicado pela metade. |
| RF-07 | 1 | Registrar auditoria de criação, leitura de prontuário, alterações, arquivamento, publicação, exportação e ações de acesso quando cada recurso existir. | O evento registra ator, consultório, ação, ID do recurso, data e desfecho. O conteúdo do prontuário e credenciais ficam fora da auditoria. Alterações clínicas bem-sucedidas e sua auditoria são gravadas de forma consistente. A consulta da trilha é restrita. |
| RF-08 | 2 | Agendar, confirmar, reagendar e cancelar consultas. Registrar comparecimento ou falta. | A API bloqueia sobreposição de consultas ativas para o mesmo profissional, inclusive sob concorrência. Cancelamento preserva o histórico e libera o horário. O horário do consultório é explícito e configurável. |
| RF-09 | 2 | Manter catálogo de alimentos e receitas e calcular totais informativos por porção. | Cada referência de composição informa fonte e versão. Unidades, conversão e arredondamento são documentados. Alterações no catálogo preservam composição e porções do plano já publicado. Os valores servem à revisão do nutricionista. |
| RF-10 | 2 | Gerar PDF de versão publicada e permitir anexar documentos ao prontuário. | O PDF identifica a versão. O acesso ao PDF e ao anexo respeita as mesmas regras do prontuário. O envio de anexos valida tipo e tamanho, e o armazenamento é privado. |
| RF-11 | 3 | Convidar equipe com papéis específicos e oferecer portal ao paciente. | Convites expiram, acessos podem ser revogados e pacientes nunca veem rascunhos ou anotações internas. Recepção visualiza apenas os dados necessários à agenda. |
| RF-12 | 3 | Adicionar lembretes, diário alimentar, relatórios e integrações financeiras conforme validação de demanda. | Cada integração recebe apenas os dados necessários. Lembretes evitam conteúdo clínico. Dados de cartão ficam sob responsabilidade do provedor de pagamento. |

## Fluxo clínico e regras de dados

1. O nutricionista cadastra o paciente e inicia o atendimento.
2. Registra a avaliação. Ao finalizar o atendimento, o sistema preserva autoria e momento do registro. Correções entram como adendos.
3. Elabora um plano e publica a primeira versão. No retorno, consulta a evolução e cria outro rascunho para revisão.
4. Publica a revisão em uma transação que preserva a versão anterior e atualiza o plano vigente.
5. Quando encerra o acompanhamento, arquiva o paciente. A política de retenção e as solicitações de titulares seguem fluxo próprio.

| Entidade | Vínculos e dados importantes |
| --- | --- |
| Consultório, usuário e vínculo | Identidade externa, papel, status e vínculo por consultório |
| Paciente | Consultório, profissional responsável, cadastro mínimo e status |
| Atendimento e adendo | Paciente, profissional, estado, data clínica e data de registro |
| Avaliação e medida | Atendimento, tipo de medida, valor decimal, unidade e data |
| Plano, versão, refeição e item | Paciente, autoria, estado, ordem, conteúdo e vigência da publicação |
| Evento de auditoria | Consultório, ator, ação, recurso, momento e desfecho |

Cada objeto clínico pertence a um consultório. O esquema deve impedir relações acidentais entre consultórios. Para alterações simultâneas, detectar edição desatualizada e retornar conflito ou usar pré-condição HTTP. Escolher uma estratégia, testá-la e documentá-la.

## Contrato para o futuro front-end

- Manter a especificação OpenAPI na mesma revisão do código, com operações, autenticação, campos obrigatórios e opcionais, exemplos fictícios e respostas de erro. Usar um prefixo como `/api/v1` e documentar mudanças incompatíveis.
- Dar nomes estáveis aos campos e operações em inglês. Usar português nas instruções e nos exemplos para o usuário. Identificadores devem ser opacos. Documentar datas civis e horários em ISO 8601, com fuso ou deslocamento para os horários de agenda.
- Listas devem ter filtros documentados, ordenação estável, limite de página e formato previsível. Separar dados de entrada e resposta das estruturas internas do banco.
- Usar `application/problem+json` para erros de aplicação. Documentar códigos de campo que a interface possa traduzir, os casos de 400, 401, 403, 404 e 409 e respostas de segurança que tenham formato próprio.
- Descrever no README como o futuro front-end autentica, quais permissões usa, como trata sessão vencida e como executa o fluxo paciente, atendimento e plano. Para login no navegador, usar Authorization Code com PKCE e definir a estratégia de sessão antes da integração.

## Segurança, privacidade e operação

| ID | Requisito | Como verificar |
| --- | --- | --- |
| RNF-01 | Usar Spring Security e um provedor OIDC. Se a API aceitar JWT, verificar assinatura, emissor, audiência e validade. Exigir MFA para profissionais antes do uso real. | Testar credencial ausente, expirada e com emissor ou audiência incorretos, papel incompatível, vínculo desativado e tentativa de acessar objetos de outro consultório. Confirmar MFA no provedor de produção. |
| RNF-02 | Validar entradas, limitar tamanho de requisições e páginas, usar parâmetros em SQL e restringir CORS a origens necessárias. Proteger operações contra CSRF quando a autenticação usar cookies. | Testar tipos e campos inválidos, acesso entre consultórios, vazamento de dados em respostas de erro e limites de entrada. |
| RNF-03 | Usar HTTPS em produção, segredos fora do repositório e privilégios mínimos no banco. Configurar criptografia e controle de acesso para banco, arquivos e backups. | Revisar configuração do ambiente e executar restauração em ambiente isolado. Compartilhar com agentes apenas dados sintéticos e saídas de diagnóstico sem segredos. |
| RNF-04 | Limitar dados coletados à finalidade de cada fluxo. Manter prontuário, credenciais, tokens e corpos de requisição clínica fora dos logs. | Validar o inventário de campos e os logs. Antes de dados reais, documentar bases legais, responsáveis, retenção, exportação, solicitações de titulares e resposta a incidentes. |
| RNF-05 | Garantir build local reproduzível e testes automatizados com dados sintéticos. | A partir de uma cópia limpa, seguir o README, iniciar o ambiente de desenvolvimento, executar os testes e testar autenticação e um caso de uso real com PostgreSQL e provedor de identidade local. |
| RNF-06 | Monitorar disponibilidade e erros com logs sanitizados, métricas e identificador de requisição. Definir frequência de backup, perda máxima tolerável e prazo de recuperação antes do uso real. | Simular uma falha, verificar o alerta e confirmar que o backup pode ser restaurado dentro do prazo acordado. |

Dados relativos à saúde são dados pessoais sensíveis segundo a LGPD. A base legal aplicável, os prazos de guarda e as regras profissionais para o prontuário devem ser validados com quem responde pela operação antes do lançamento. Arquivar um paciente, atender a um pedido de titular e eliminar dados são operações distintas. [LGPD](https://www.planalto.gov.br/ccivil_03/_ato2015-2018/2018/lei/l13709compilado.htm) · [Guia de segurança da ANPD](https://www.gov.br/anpd/pt-br/centrais-de-conteudo/materiais-educativos-e-publicacoes/guia-orientativo-sobre-seguranca-da-informacao-para-agentes-de-tratamento-de-pequeno-porte) · [Resoluções do CFN](https://www.cfn.org.br/index.php/legislacao/resolucoes/)

## Ambiente e ordem de execução

**Base proposta.** Java LTS compatível com uma versão estável e mantida do Spring Boot, Maven Wrapper, PostgreSQL, Flyway e Docker Compose para as dependências locais. Usar monólito organizado por domínio. Selecionar versões suportadas e registrá-las no README. Usar JUnit e testes de integração com PostgreSQL para autorização, migrações e persistência. Um provedor OIDC local pode ser incluído no Compose com contas fictícias.

| Ordem | Tarefa para o agente | Entrega esperada |
| --- | --- | --- |
| 1 | Preparar a fundação da etapa 0. | Maven Wrapper, projeto Spring Boot, Compose, PostgreSQL, primeira migração, endpoint de saúde, README, OpenAPI inicial e verificação local. |
| 2 | Adicionar autenticação e isolamento. | Validar tokens e vínculos, cadastrar cenários sintéticos de dois consultórios e demonstrar testes de bloqueio entre eles. |
| 3 | Entregar cadastro e prontuário em tarefas pequenas. | Implementar RF-02, depois RF-03 e RF-04. Incluir auditoria e documentação junto com cada fluxo. |
| 4 | Entregar planos e evolução. | Implementar RF-05 e RF-06 com testes do histórico, concorrência e preservação das versões publicadas. |

## Decisões para validar com o nutricionista

- O produto será para um consultório próprio ou oferecido a clínicas independentes? Confirmar compartilhamento de prontuário e substituição de profissional antes de definir permissões de equipe.
- Quais campos da anamnese e medidas são indispensáveis no primeiro atendimento? O sistema atenderá menores ou pessoas com representante legal no lançamento?
- Basta um plano vigente por paciente? Haverá publicações com data futura, planos simultâneos por objetivo ou revisão por outro profissional?
- Quais documentos precisam ser gerados e qual é o processo de correção e assinatura adotado pela clínica?
- Quem pode exportar dados, qual é a política de retenção e onde o serviço, os backups e os anexos serão hospedados?

## Decisões já tomadas

- **Catálogo de alimentos (RF-09):** modelo híbrido. A base inicial vem do USDA FoodData Central (CC0, domínio público; citar a fonte), em CSV oficial versionado. O consultório poderá cadastrar alimentos próprios. Cada registro grava `fonte` e `versão`, e o modelo fica aberto para outras fontes. A TACO (NEPA/Unicamp) fica como fonte futura, pois só encontrei a 2ª edição (2006) em PDF. A TBCA-USP fica fora enquanto não houver licença para uso em produto. Registrado em 03/12/2026, alterado de TACO para USDA no mesmo dia.

As decisões clínicas e legais podem ser registradas à medida que forem confirmadas. A etapa 0 e os fluxos iniciais com dados sintéticos podem começar com as premissas deste documento.
