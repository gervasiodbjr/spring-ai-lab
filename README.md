[Português](README.pt-BR.md) | [English](README.md)

# Spring AI Lab — `com.gervasiodbjr:spring-ai-lab`

Web playground for studying **Spring AI 2.1.1-SNAPSHOT** (Spring Boot 4.2): one screen per feature,
all in the same fictional domain, **Lab DTVM**, a fund administrator with synthetic data.
The full plan (22 modules, 6 phases) is in [docs/planejamento.en.md](docs/planejamento.en.md) and in the
diagram in [docs/](docs/).

## Status

| Module | Status |
| --- | --- |
| 1 · Basic chat (`ChatClient` `.call()` × `.stream()` via SSE) | done |
| 2 · Provider switching (Portable Model API, providers side by side) | done |
| 3 · Prompts and templates (`PromptTemplate`, `StTemplateRenderer`, system × user) | done |
| 4 · Structured output (`.entity(...)`, `BeanOutputConverter`, native output, `validateSchema()`) | done |
| 5 · Multimodal (`Media`, `UserMessage` with `TextPart` and `MediaPart`, image → record) | done |
| 6 · Tools (`@Tool`, `ToolCallbacks`, `ToolContext`, timeline of calls) | done |
| 7 · Many tools (`ToolSearchToolCallingAdvisor`, regex and Lucene indexes, 51 tools, token comparison) | done |
| 8 · Human approval (`requiresConfirmation`, `ToolCallConfirmationPolicy`, `ToolCallDecisions`, Approve/Reject button) | done |
| 9 · Conversations (Session API: `SessionService` JDBC/H2, `SessionAdvisors`, compaction by window and by summary, `conversation_search`) | done |
| 10 · Advisors (`ChatClient` chain, `SafeGuardAdvisor`, `SimpleLoggerAdvisor`, custom `BaseAdvisor`, request and response before and after each link) | done |
| 11 · ETL ingestion (`PagePdfDocumentReader`, `TikaDocumentReader`, `JsoupDocumentReader`, `TextReader`, `TokenTextSplitter`, chunks and metadata) | done |
| 12 · RAG (`RetrievalAugmentationAdvisor`, `SimpleVectorStore`, `EmbeddingModel` per provider, scored snippets, metadata filter in text, comparison with and without RAG) | done |
| 13 · Semantic cache (`SemanticCacheAdvisor`, in-memory `SemanticCache` and `DefaultSemanticCache` on Redis, scope, threshold, TTL, hit × miss with score and avoided call) | done |
| 14 · Embeddings (`EmbeddingModel`, batch `embedForResponse`, cosine similarity matrix as heatmap, norm and most similar pairs) | done |
| 15 · Image and audio (`ImageModel`, `TextToSpeechModel` with `stream()`, `TranscriptionModel`; OpenAI and Gemini) | done |
| 17 · Decision (`DecisionModel`, `ChoiceQuestion`, `ScoreQuestion`, `YesNoQuestion`, probabilities per answer, thresholds in code, ticket triage; OpenAI and Ollama) | done |
| 18 · Agents (workflow patterns over the `ChatClient`: chain with a gate, routing with `responseEntity` and `switch`, parallelization with virtual threads, evaluator-optimizer with an iteration cap; each call of the flow appears on screen) | done |
| 19 · MCP client (`McpSyncClient` over stdio and Streamable HTTP, handshake, server tools, resources and prompts, `SyncMcpToolCallbackProvider` delivering the tools to the `ChatClient`, only read-only ones enabled by default, manual `tools/call`) | done |
| 20 · MCP server (`spring-ai-starter-mcp-server-webmvc`, `@McpTool`, `@McpResource` and `@McpPrompt` at `/mcp`, commands to connect Claude Code, Claude Desktop and IntelliJ, inspection with the module 19 client) | done |
| 21 · Observability (`ObservationRegistry` with an `ObservationHandler` that collects in memory the spans of the `ChatClient`, advisors, model and tools; trace tree per question, tokens and metrics table; export to Tempo/Grafana described in the Code tab) | done |
| 22 · Evaluation (`RelevancyEvaluator` and `FactCheckingEvaluator` with a judge model over a battery of 7 RAG questions, inside and outside the corpus, and manual evaluation of any answer; the Testcontainers tests were left out, see below) | done |
| 23 · Administrator agent (Session API + RAG + tools from the Lab's own MCP server + `emitirOrdem` with human confirmation, in a single turn, with timeline and degradation with a warning when RAG or MCP go down) | done |
| 16 · Moderation and guardrails (OpenAI `ModerationModel` with categories and scores, `SafeGuardAdvisor`, custom input guardrails (CPF masking) and output guardrails (return promise) as `CallAdvisor`, `GuardrailRefusal` and `GuardrailRefusalException`, retry with Spring Framework 7 `RetryTemplate` over simulated failures) | done |

## Structure

```
spring-ai-lab (parent pom: Boot 4.2.0 + Spring AI 2.1.1-SNAPSHOT BOM + snapshot repositories)
├── lab-core        fictional domain (Fundo, Cliente, Posicao, DadosSinteticos) and module catalog
├── lab-provedores  ChatModels for Ollama, OpenAI, Anthropic, Gemini and OpenRouter, built from lab.ai.*
├── lab-chat        phase 1 — fundamentals (ChatBasicoService, TrocaProvedorService, PromptsService,
│                   SaidaEstruturadaService, MultimodalService; module 10: AdvisorsService, AdvisorsLab,
│                   AdvisorObservado)
├── lab-midia       module 15 — image, speech and transcription (ImagemAudioService)
├── lab-tools       phase 2 — modules 6 to 8: FerramentasLab (@Tool), FerramentasService, GravadorFerramentas (timeline),
│                   CatalogoFerramentas (51 tools) BuscaFerramentasService (Tool Search),
│                   AprovacaoService, OrdensLab and LivroDeOrdens (module 8, human approval)
├── lab-sessoes     module 9 — Session API: SessoesConfiguration (SessionService over JDBC/H2 in ./dados),
│                   ConversasService (SessionAdvisors, compaction, recall, event log)
├── lab-ingestao    module 11 — IngestaoService (PDF, Tika, Jsoup and text readers + TokenTextSplitter),
│                   DocumentosSinteticos (fictional regulation in TXT, HTML, PDF and DOCX)
├── lab-rag         module 12 — RagService (index, search with filter, ask with RAG), RegulamentosLab (corpus of
│                   3 fictional funds with metadata)
├── lab-agentes     module 18 — AgentesService (chain, routing, parallelization and evaluator-optimizer over the ChatClient)
├── lab-mcp         modules 19 and 20 — McpClienteService (stdio and HTTP connections on demand, lab.mcp.conexoes) and
│                   ServidorMcpLab (@McpTool, @McpResource and @McpPrompt over FerramentasLab)
├── lab-observabilidade  module 21 — ColetorObservacoes (Micrometer handler) and ObservabilidadeService
├── lab-avaliacao   module 22 — AvaliacaoService (relevance and faithfulness evaluators, battery over the RAG)
├── lab-guardrails  module 16 — GuardrailsService (moderation, input and output guardrails, retry with simulated failure)
├── lab-agente      module 23 — AgenteService (session, RAG, MCP and tool with confirmation in the same flow)
└── lab-app         Spring Boot: Spring MVC + Thymeleaf + HTMX, screens, controllers and application.yaml
```

New resource groups become new Maven modules (`lab-tools`, `lab-rag`, `lab-mcp`…), each with the
starters it needs, and are added as a dependency of `lab-app`. To turn on a screen, implement it, create the
template at `lab-app/src/main/resources/templates/modulos/{slug}.html` and set `implementado = true`
in `ModuloLab`.

## Providers and models

Providers are configured under `lab.ai.provedores` in the [application.yaml](lab-app/src/main/resources/application.yaml). Each entry has a free-form id, a `tipo`
(`ollama`, `openai`, `anthropic` or `gemini`), the `api-key`, an optional `base-url` and the list of
`modelos` (the first one is the default). On the screen, a provider without a key appears disabled, and the model
field suggests the list from the yaml but accepts any name.

| id | tipo | Environment variable |
| --- | --- | --- |
| `ollama` | `ollama` | `OLLAMA_BASE_URL` (optional, default `http://localhost:11434`) |
| `openai` | `openai` | `OPENAI_API_KEY` |
| `anthropic` | `anthropic` | `ANTHROPIC_API_KEY` |
| `gemini` | `gemini` | `GEMINI_API_KEY` (Google AI Studio key) |
| `openrouter` | `openai` with `base-url: https://openrouter.ai/api/v1` | `OPENROUTER_API_KEY` |

Two options handle differences that the portable API does not hide:

- `max-completion-tokens: true` (type `openai`): sends `maxTokens` as `max_completion_tokens`. Current OpenAI
  models reject `max_tokens`.
- `aceita-temperatura: false`: does not send the temperature. OpenAI reasoning models only accept the
  default value; on Anthropic that is already the default, because the 2026-10-21 API no longer accepts temperature.

Embedding models (modules 12 to 14): `embeddings` inside the provider (OpenAI, Ollama and Gemini; Anthropic has no
`EmbeddingModel` in Spring AI). Gemini uses the separate artifact `spring-ai-google-genai-embedding`.

Media models (module 15): in the Lab, `ImageModel`, `TextToSpeechModel` and `TranscriptionModel` come from the
`openai` (`spring-ai-openai`) and `gemini` (`spring-ai-google-genai-image`, `-tts` and
`-transcription`, artifacts separate from chat) types. Ollama and Anthropic have none of the three in Spring AI.
The models live in `midia.imagem`, `midia.fala` and `midia.transcricao` inside the provider; the screen
only offers the providers that have these lists (today, OpenAI and Gemini). A compatible API that transcribes,
such as Groq's, is added with `tipo: openai`, its `base-url` and only `midia.transcricao`.

Gemini (chat and media) uses a `Client` from the google-genai SDK pinned to the `v1beta` API (`ClienteGemini`). The SDK
2.x would use `v1`, which does not serve preview models (`gemini-3-flash-preview`) or the `-latest` aliases.

Gemini does not have everything OpenAI has: the image takes an aspect ratio (`aspectRatio`) instead of a size and has
no quality setting; speech always comes out as WAV, with no speed setting, and `stream()` returns a single chunk; the
transcription returns only text. The screen sends the same request to both and warns about what was left out.

Any other API compatible with OpenAI's (Groq, LM Studio, vLLM...) is added the same way as
OpenRouter, with `tipo: openai` and another `base-url`. `lab.ai.padrao` chooses the provider used when the
screen does not choose one; it also becomes the `ChatModel` of the `ChatClient.Builder` that Spring injects.

Why not just use the starters: auto-configuration activates **one** ChatModel at a time (`spring.ai.model.chat`).
The Lab turns that off (`spring.ai.model.chat: none`) and `lab-provedores` builds the ChatModels with the
builders of each implementation, so that several can coexist (module 2 compares providers side by side).

## Running

Prerequisites: Java 21+, Maven 3.9+ and at least one provider: [Ollama](https://ollama.com) at
`localhost:11434` (installed directly or with `docker compose up ollama`) or the key of a cloud provider. The app starts
even without Ollama running. To use Ollama, download the model:

```bash
ollama pull qwen3
```

```bash
mvn -U clean install
```

Export the keys of the cloud providers you are going to use, for example:

```bash
export ANTHROPIC_API_KEY=...
```

```bash
mvn -pl lab-app spring-boot:run
```

Open http://localhost:8080.

The UI is available in Portuguese (default) and in English, via the language menu or with `?lang=en|pt-BR` in the URL.

> **Maven:** the project uses the `~/.m2_particular` directory, not `~/.m2`. The
> [.mvn/maven.config](.mvn/maven.config) passes `--settings=~/.m2_particular/settings.xml` to every `mvn`
> run in this folder, and that settings file points the local repository to `~/.m2_particular/repository`.
> Snapshots change every day: `-U` forces the update.

## MCP (modules 19 and 20)

- The module 20 server starts together with the app, at `http://localhost:8080/mcp` (Streamable HTTP, **without authentication**:
  synthetic data only, only on `localhost`). The module 20 screen shows the commands to connect clients.
- The module 19 connections are configured in `lab.mcp.conexoes` and open from the screen. `lab-local` needs nothing;
  `filesystem` and `github` use `npx` (Node.js), which downloads the package on the first connection. The GitHub one requires
  `GITHUB_TOKEN` (use a read-only token); the file one reads the folder `LAB_MCP_PASTA` (default `./docs`).

## Observability, evaluation and final agent (modules 21 to 23)

- The app's `ObservationRegistry` is created by `lab-observabilidade` (only when no other one exists) and handed by
  `lab-provedores` to the ChatModels, the `ToolCallingManager` and the `ChatClient`s built by `chatClientBuilder`. Screens that
  create the client with `ChatClient.builder(model)` directly do not generate ChatClient spans. The collector keeps the last 2000
  spans in memory; to export for real, use Actuator + `micrometer-tracing-bridge-otel` + an OTLP exporter.
- The module 22 evaluators are models judging models: use a judge different from the one that answers and check a sample by hand. The
  battery makes 3 calls per question (answer, relevance, faithfulness). The Testcontainers tests from the plan
  were not done: the Lab's tests use a fake HTTP server and do not depend on Docker.
- The module 23 agent writes to the session only the question and the final answer of each turn, and the queries go through
  the app's own MCP server (`lab-local`), which must be running; without it, it falls back to the local tools with a warning.

## Moderation and guardrails (module 16)

- The `ModerationModel` exists only for the `openai` type (OpenAI or a compatible API that implements `/v1/moderations`); the
  other providers have no moderation in Spring AI. The moderation screen has not been exercised against the real API.
- The screen's retry injects simulated failures (`TransientAiException`/`NonTransientAiException`) around the chosen model:
  the provider does not fail on demand. The final answer, once the failures end, comes from the real model.
- `SafeGuardAdvisor` compares plain text (it matches "senha" in "senhor"): it is the first barrier, not the defense.

## MCP Gateway (`expose-mcp-client-tools`)

The `gateway` profile (`application-gateway.yaml`, off by default) turns on `spring.ai.mcp.server.expose-mcp-client-tools`
and, at startup, opens a `spring.ai.mcp.client.streamable-http` connection to a downstream server
(`LAB_MCP_DOWNSTREAM`, default `http://localhost:8081`). The downstream tools are also exposed through `/mcp`, **with their original name, without a prefix**:
if the downstream has a tool with the same name as one from the Lab, the app does not start
(`Tool with name '...' is already registered`). For a pure gateway, turn off the Lab's tools with
`--spring.ai.mcp.server.annotation-scanner.enabled=false`.
