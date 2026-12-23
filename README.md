[Português](README.md) | [English](README.en.md)

# Spring AI Lab — `com.gervasiodbjr:spring-ai-lab`

Playground web para estudar o **Spring AI 2.1.1-SNAPSHOT** (Spring Boot 4.2): uma tela por recurso,
todas no mesmo domínio fictício, a **Lab DTVM**, uma administradora de fundos com dados sintéticos.
O plano completo (22 módulos, 6 fases) está em [docs/planejamento.md](docs/planejamento.md) e no
diagrama em [docs/](docs/).

## Estado

| Módulo | Situação |
| --- | --- |
| 1 · Chat básico (`ChatClient` `.call()` × `.stream()` via SSE) | pronto |
| 2 · Troca de provedor (Portable Model API, provedores lado a lado) | pronto |
| 3 · Prompts e templates (`PromptTemplate`, `StTemplateRenderer`, system × user) | pronto |
| 4 · Saída estruturada (`.entity(...)`, `BeanOutputConverter`, saída nativa, `validateSchema()`) | pronto |
| 5 · Multimodal (`Media`, `UserMessage` com `TextPart` e `MediaPart`, imagem → record) | pronto |
| 6 · Ferramentas (`@Tool`, `ToolCallbacks`, `ToolContext`, timeline das chamadas) | pronto |
| 7 · Muitas ferramentas (`ToolSearchToolCallingAdvisor`, índices regex e Lucene, 51 tools, comparação de tokens) | pronto |
| 8 · Aprovação humana (`requiresConfirmation`, `ToolCallConfirmationPolicy`, `ToolCallDecisions`, botão Aprovar/Recusar) | pronto |
| 9 · Conversas (Session API: `SessionService` JDBC/H2, `SessionAdvisors`, compaction por janela e por resumo, `conversation_search`) | pronto |
| 10 · Advisors (cadeia do `ChatClient`, `SafeGuardAdvisor`, `SimpleLoggerAdvisor`, `BaseAdvisor` próprios, request e response antes e depois de cada elo) | pronto |
| 11 · Ingestão ETL (`PagePdfDocumentReader`, `TikaDocumentReader`, `JsoupDocumentReader`, `TextReader`, `TokenTextSplitter`, chunks e metadados) | pronto |
| 12 · RAG (`RetrievalAugmentationAdvisor`, `SimpleVectorStore`, `EmbeddingModel` por provedor, trechos com score, filtro de metadados em texto, comparação com e sem RAG) | pronto |
| 13 · Cache semântico (`SemanticCacheAdvisor`, `SemanticCache` em memória e `DefaultSemanticCache` no Redis, escopo, limiar, TTL, acerto × falha com score e chamada evitada) | pronto |
| 14 · Embeddings (`EmbeddingModel`, `embedForResponse` em lote, matriz de similaridade do cosseno como heatmap, norma e pares mais parecidos) | pronto |
| 15 · Imagem e áudio (`ImageModel`, `TextToSpeechModel` com `stream()`, `TranscriptionModel`; OpenAI e Gemini) | pronto |
| 17 · Decision (`DecisionModel`, `ChoiceQuestion`, `ScoreQuestion`, `YesNoQuestion`, probabilidades por resposta, limiares no código, triagem de ticket; OpenAI e Ollama) | pronto |
| 18 · Agentes (workflow patterns sobre o `ChatClient`: chain com porta, routing com `responseEntity` e `switch`, parallelization com threads virtuais, evaluator-optimizer com teto de iterações; cada chamada do fluxo aparece na tela) | pronto |
| 19 · MCP client (`McpSyncClient` por stdio e Streamable HTTP, handshake, tools, resources e prompts do servidor, `SyncMcpToolCallbackProvider` entregando as tools ao `ChatClient`, só as de leitura marcadas por padrão, chamada manual de `tools/call`) | pronto |
| 20 · MCP server (`spring-ai-starter-mcp-server-webmvc`, `@McpTool`, `@McpResource` e `@McpPrompt` em `/mcp`, comandos para ligar Claude Code, Claude Desktop e IntelliJ, inspeção pelo cliente do módulo 19) | pronto |
| 21 · Observabilidade (`ObservationRegistry` com um `ObservationHandler` que coleta em memória os spans do `ChatClient`, dos advisors, do modelo e das tools; árvore do trace por pergunta, tokens e tabela de métricas; export para Tempo/Grafana descrito na aba Código) | pronto |
| 22 · Avaliação (`RelevancyEvaluator` e `FactCheckingEvaluator` com um modelo juiz sobre uma bateria de 7 perguntas do RAG, dentro e fora do corpus, e avaliação manual de uma resposta qualquer; os testes de Testcontainers ficaram de fora, ver abaixo) | pronto |
| 23 · Agente da administradora (Session API + RAG + tools do servidor MCP do próprio Lab + `emitirOrdem` com confirmação humana, num turno só, com linha do tempo e degradação com aviso quando RAG ou MCP caem) | pronto |
| 16 · Moderação e guardrails (`ModerationModel` da OpenAI com categorias e scores, `SafeGuardAdvisor`, guardrails próprios de entrada (máscara de CPF) e de saída (promessa de retorno) como `CallAdvisor`, `GuardrailRefusal` e `GuardrailRefusalException`, retry com `RetryTemplate` do Spring Framework 7 sobre falhas simuladas) | pronto |

## Estrutura

```
spring-ai-lab (pom pai: Boot 4.2.0 + BOM do Spring AI 2.1.1-SNAPSHOT + repositórios de snapshot)
├── lab-core        domínio fictício (Fundo, Cliente, Posicao, DadosSinteticos) e catálogo dos módulos
├── lab-provedores  ChatModels de Ollama, OpenAI, Anthropic, Gemini e OpenRouter, montados a partir de lab.ai.*
├── lab-chat        fase 1 — fundamentos (ChatBasicoService, TrocaProvedorService, PromptsService,
│                   SaidaEstruturadaService, MultimodalService; módulo 10: AdvisorsService, AdvisorsLab,
│                   AdvisorObservado)
├── lab-midia       módulo 15 — imagem, fala e transcrição (ImagemAudioService)
├── lab-tools       fase 2 — módulos 6 a 8: FerramentasLab (@Tool), FerramentasService, GravadorFerramentas (timeline),
│                   CatalogoFerramentas (51 tools) BuscaFerramentasService (Tool Search),
│                   AprovacaoService, OrdensLab e LivroDeOrdens (módulo 8, aprovação humana)
├── lab-sessoes     módulo 9 — Session API: SessoesConfiguration (SessionService sobre JDBC/H2 em ./dados),
│                   ConversasService (SessionAdvisors, compaction, recall, log de eventos)
├── lab-ingestao    módulo 11 — IngestaoService (leitores PDF, Tika, Jsoup e texto + TokenTextSplitter),
│                   DocumentosSinteticos (regulamento fictício em TXT, HTML, PDF e DOCX)
├── lab-rag         módulo 12 — RagService (indexar, buscar com filtro, perguntar com RAG), RegulamentosLab (corpus de
│                   3 fundos fictícios com metadados)
├── lab-agentes     módulo 18 — AgentesService (chain, routing, parallelization e evaluator-optimizer sobre o ChatClient)
├── lab-mcp         módulos 19 e 20 — McpClienteService (conexões stdio e HTTP sob demanda, lab.mcp.conexoes) e
│                   ServidorMcpLab (@McpTool, @McpResource e @McpPrompt sobre a FerramentasLab)
├── lab-observabilidade  módulo 21 — ColetorObservacoes (handler do Micrometer) e ObservabilidadeService
├── lab-avaliacao   módulo 22 — AvaliacaoService (evaluators de relevância e de fidelidade, bateria sobre o RAG)
├── lab-guardrails  módulo 16 — GuardrailsService (moderação, guardrails de entrada e saída, retry com falha simulada)
├── lab-agente      módulo 23 — AgenteService (sessão, RAG, MCP e tool com confirmação no mesmo fluxo)
└── lab-app         Spring Boot: Spring MVC + Thymeleaf + HTMX, telas, controllers e application.yaml
```

Novos grupos de recursos viram novos módulos Maven (`lab-tools`, `lab-rag`, `lab-mcp`…), cada um com os
starters que precisa, e entram como dependência do `lab-app`. Para ligar uma tela, implemente-a, crie o
template em `lab-app/src/main/resources/templates/modulos/{slug}.html` e marque `implementado = true`
em `ModuloLab`.

## Provedores e modelos

Os provedores ficam em `lab.ai.provedores` no
[application.yaml](lab-app/src/main/resources/application.yaml). Cada entrada tem um id livre, um `tipo`
(`ollama`, `openai`, `anthropic` ou `gemini`), a `api-key`, uma `base-url` opcional e a lista de
`modelos` (o primeiro é o padrão). Na tela, o provedor sem chave aparece desabilitado e o campo de
modelo sugere a lista do yaml, mas aceita qualquer nome.

| id | tipo | Variável de ambiente |
| --- | --- | --- |
| `ollama` | `ollama` | `OLLAMA_BASE_URL` (opcional, padrão `http://localhost:11434`) |
| `openai` | `openai` | `OPENAI_API_KEY` |
| `anthropic` | `anthropic` | `ANTHROPIC_API_KEY` |
| `gemini` | `gemini` | `GEMINI_API_KEY` (chave do Google AI Studio) |
| `openrouter` | `openai` com `base-url: https://openrouter.ai/api/v1` | `OPENROUTER_API_KEY` |

Duas opções tratam diferenças que a API portável não esconde:

- `max-completion-tokens: true` (tipo `openai`): envia o `maxTokens` como `max_completion_tokens`. Os
  modelos atuais da OpenAI recusam `max_tokens`.
- `aceita-temperatura: false`: não envia a temperatura. Os modelos de raciocínio da OpenAI só aceitam o
  valor padrão; na Anthropic esse já é o padrão, porque a API 2026-10-21 não aceita mais temperatura.

Modelos de embedding (módulos 12 a 14): `embeddings` dentro do provedor (OpenAI, Ollama e Gemini; a Anthropic não tem
`EmbeddingModel` no Spring AI). O Gemini usa o artefato separado `spring-ai-google-genai-embedding`.

Modelos de mídia (módulo 15): no Lab, `ImageModel`, `TextToSpeechModel` e `TranscriptionModel` vêm dos
tipos `openai` (`spring-ai-openai`) e `gemini` (`spring-ai-google-genai-image`, `-tts` e
`-transcription`, artefatos separados do chat). Ollama e Anthropic não têm nenhum dos três no Spring AI.
Os modelos ficam em `midia.imagem`, `midia.fala` e `midia.transcricao` dentro do provedor; a tela só
oferece os provedores que têm essas listas (hoje, a OpenAI e o Gemini). Uma API compatível que transcreve,
como a da Groq, entra com `tipo: openai`, a `base-url` dela e só `midia.transcricao`.

O Gemini (chat e mídia) usa um `Client` do SDK google-genai fixado na API `v1beta` (`ClienteGemini`). O SDK
2.x usaria a `v1`, que não serve os modelos preview (`gemini-3-flash-preview`) nem os aliases `-latest`.

O Gemini não tem tudo o que a OpenAI tem: a imagem recebe proporção (`aspectRatio`) em vez de tamanho e
não tem qualidade; a fala sai sempre em WAV, sem velocidade, e o `stream()` devolve um pedaço só; a
transcrição devolve só texto. A tela manda o mesmo pedido aos dois e avisa o que ficou de fora.

Qualquer outra API compatível com a da OpenAI (Groq, LM Studio, vLLM...) entra do mesmo jeito que o
OpenRouter, com `tipo: openai` e outra `base-url`. `lab.ai.padrao` escolhe o provedor usado quando a
tela não escolhe nenhum; ele também vira o `ChatModel` do `ChatClient.Builder` que o Spring injeta.

Por que não usar só os starters: a autoconfig ativa **um** ChatModel por vez (`spring.ai.model.chat`).
O Lab desliga isso (`spring.ai.model.chat: none`) e o `lab-provedores` monta os ChatModels com os
builders de cada implementação, para que vários convivam (o módulo 2 compara provedores lado a lado).

## Rodando

Pré-requisitos: Java 21+, Maven 3.9+ e pelo menos um provedor: o [Ollama](https://ollama.com) em
`localhost:11434` (instalado direto ou com `docker compose up ollama`) ou a chave de um provedor de
nuvem. O app sobe mesmo sem o Ollama no ar. Para usar o Ollama, baixe o modelo:

```bash
ollama pull qwen3
```

```bash
mvn -U clean install
```

Exporte as chaves dos provedores de nuvem que for usar, por exemplo:

```bash
export ANTHROPIC_API_KEY=...
```

```bash
mvn -pl lab-app spring-boot:run
```

Abra http://localhost:8080.

A interface está disponível em português (padrão) e em inglês, pelo menu de idioma ou com `?lang=en|pt-BR` na URL.

> **Maven:** o projeto usa o diretório `~/.m2_particular`, não o `~/.m2`. O
> [.mvn/maven.config](.mvn/maven.config) passa `--settings=~/.m2_particular/settings.xml` a todo `mvn`
> executado nesta pasta, e esse settings aponta o repositório local para `~/.m2_particular/repository`.
> Snapshots mudam todo dia: o `-U` força a atualização.

## MCP (módulos 19 e 20)

- O servidor do módulo 20 sobe junto com o app, em `http://localhost:8080/mcp` (Streamable HTTP, **sem autenticação**:
  só dados sintéticos, só em `localhost`). A tela do módulo 20 mostra os comandos para ligar clientes.
- As conexões do módulo 19 ficam em `lab.mcp.conexoes` e abrem pela tela. `lab-local` não precisa de nada;
  `filesystem` e `github` usam o `npx` (Node.js), que baixa o pacote na primeira conexão. A de GitHub precisa de
  `GITHUB_TOKEN` (use um token só de leitura); a de arquivos lê a pasta `LAB_MCP_PASTA` (padrão `./docs`).

## Observabilidade, avaliação e agente final (módulos 21 a 23)

- O `ObservationRegistry` do app é criado pelo `lab-observabilidade` (só quando nenhum outro existe) e entregue pelo
  `lab-provedores` aos ChatModels, ao `ToolCallingManager` e aos `ChatClient`s montados por `chatClientBuilder`. Telas que
  criam o cliente com `ChatClient.builder(model)` direto não geram spans de ChatClient. O coletor guarda os últimos 2000
  spans em memória; para exportar de verdade, use Actuator + `micrometer-tracing-bridge-otel` + exportador OTLP.
- Os evaluators do módulo 22 são modelos julgando modelos: use um juiz diferente do que responde e confira por amostragem.
  A bateria faz 3 chamadas por pergunta (resposta, relevância, fidelidade). Os testes com Testcontainers do planejamento
  não foram feitos: os testes do Lab usam um servidor HTTP falso e não dependem de Docker.
- O agente do módulo 23 grava na sessão só a pergunta e a resposta final de cada turno, e as consultas passam pelo
  servidor MCP do próprio app (`lab-local`), que precisa estar no ar; sem ele, cai para as tools locais com aviso.

## Moderação e guardrails (módulo 16)

- O `ModerationModel` só existe no tipo `openai` (a OpenAI ou uma API compatível que implemente `/v1/moderations`); os
  outros provedores não têm moderação no Spring AI. A tela de moderação não foi exercitada contra a API real.
- O retry da tela injeta falhas simuladas (`TransientAiException`/`NonTransientAiException`) em volta do modelo escolhido:
  o provedor não falha sob demanda. A resposta final, quando as falhas acabam, é do modelo de verdade.
- O `SafeGuardAdvisor` compara texto puro (acha "senha" em "senhor"): é a primeira barreira, não a defesa.

## Gateway MCP (`expose-mcp-client-tools`)

O perfil `gateway` (`application-gateway.yaml`, desligado por padrão) liga `spring.ai.mcp.server.expose-mcp-client-tools`
e abre, na partida, uma conexão `spring.ai.mcp.client.streamable-http` com um servidor downstream
(`LAB_MCP_DOWNSTREAM`, padrão `http://localhost:8081`). As tools do downstream saem também por `/mcp`, **com o nome
original, sem prefixo**: se o downstream tiver uma tool com o mesmo nome de uma do Lab, o app não sobe
(`Tool with name '...' is already registered`). Para um gateway puro, desligue as tools do Lab com
`--spring.ai.mcp.server.annotation-scanner.enabled=false`.
