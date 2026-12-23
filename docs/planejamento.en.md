[Português](planejamento.md) | [English](planejamento.en.md)

The `main` branch of spring-ai is on version **2.1.1-SNAPSHOT** and requires **Spring Boot 4.2.x** (the `pom.xml` uses Boot 4.2.0). Because it is a snapshot, this version is not in the regular Maven Central. You have two ways to use it: download it from the snapshot repository or build the code yourself.



### Option 1 — Use the snapshot repository (recommended)



**Maven (`pom.xml`)**



```
<parent>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-parent</artifactId>
  <version>4.2.0</version>
</parent>

<properties>
  <spring-ai.version>2.1.1-SNAPSHOT</spring-ai.version>
</properties>

<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.springframework.ai</groupId>
      <artifactId>spring-ai-bom</artifactId>
      <version>${spring-ai.version}</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependencies>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-web</artifactId>
  </dependency>
  <!-- choose the provider: openai, anthropic, ollama, bedrock... -->
  <dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-starter-model-openai</artifactId>
  </dependency>
</dependencies>

<repositories>
  <repository>
    <id>central-portal-snapshots</id>
    <url>https://central.sonatype.com/repository/maven-snapshots/</url>
    <releases><enabled>false</enabled></releases>
    <snapshots><enabled>true</enabled></snapshots>
  </repository>
  <repository>
    <id>spring-snapshots</id>
    <url>https://repo.spring.io/snapshot</url>
    <releases><enabled>false</enabled></releases>
    <snapshots><enabled>true</enabled></snapshots>
  </repository>
</repositories>
```



**Gradle (`build.gradle`)**



```
repositories {
    mavenCentral()
    maven { url 'https://central.sonatype.com/repository/maven-snapshots/' }
    maven { url 'https://repo.spring.io/snapshot' }
}

dependencies {
    implementation platform("org.springframework.ai:spring-ai-bom:2.1.1-SNAPSHOT")
    implementation 'org.springframework.ai:spring-ai-starter-model-openai'
    implementation 'org.springframework.boot:spring-boot-starter-web'
}
```



**Caveats:**



- If your `~/.m2/settings.xml` has a `<mirror>` with `<mirrorOf>*</mirrorOf>` (common with company Nexus or Artifactory), it will intercept the snapshots. Change it to `*,!central-portal-snapshots,!spring-snapshots` or create a proxy for these repositories in Nexus.
- Snapshots change every day. Use `mvn -U clean package` to force the update, and do not use snapshots in production.



### Option 2 — Build from the source code



The README gives this path for those who want the latest version:



```
git clone https://github.com/spring-projects/spring-ai.git
cd spring-ai
./mvnw clean install -DskipTests   # without -DskipTests it runs all the tests (slow)
```



This installs `2.1.1-SNAPSHOT` into your local `~/.m2`. From then on you only need the BOM and the starters, without the remote repositories.



### How to use it



`application.properties`:



```
spring.ai.openai.api-key=${OPENAI_API_KEY}
```



A minimal controller, the same as in the README:



```
@RestController
class ChatController {

    private final ChatClient chatClient;

    ChatController(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    @GetMapping("/ai")
    String ask(@RequestParam(defaultValue = "Tell me a joke") String message) {
        return chatClient.prompt().user(message).call().content();
    }
}
```



To run with a local model, without an API key, replace the starter with `spring-ai-starter-model-ollama` and configure `spring.ai.ollama.base-url`.



If you are coming from 1.x, read the **Upgrade notes** cited in the README first. From 1.x to 2.x, Boot changed (3.5 → 4.x) and several APIs changed, such as Memory, which is now the Session API.



49 min ago.



Suggest a web system for studying and exploring the features of spring-ai 2.1.1-SNAPSHOT (old and new features, but already in the form the new version implements them)



44 min ago.



Here are three ways to build the system and, after that, the one I recommend, with one module per feature. The names of the features come from the README of `main` (2.1.1-SNAPSHOT). The exact names of classes and methods of new features, such as the Session API, Tool Search, Decision and Semantic Caching, may still change in the snapshot. Check the reference doc before coding.



### Three possible formats



**1\. "Spring AI Lab": a playground with one module per feature.** It is a web application with a side menu. Each screen demonstrates one feature, shows the Java code that supports it and lets you change the parameters (model, temperature, advisors on or off). It is the best format for systematic study.



**2\. A single product that uses everything.** For example, a "Fund Operations Assistant": a chat that answers about fund regulations (RAG over CVM 175 PDFs), queries positions through tool calling, extracts data from documents into POJOs and exposes everything as an MCP server. It is more realistic, but the features are mixed together and it is harder to isolate each one.



**3\. A hybrid (the one I recommend).** It is the Lab from format 1, but all modules use the same fictional domain: a brokerage or fund administrator, with synthetic data. You study each feature in isolation and, at the end, put everything together in an agent that uses all of them.



### The hybrid Lab, module by module



| \# | Module (screen) | Feature of 2.1.x | What the screen does |
| --- | --- | --- | --- |
| 1 | Basic chat | `ChatClient` (sync and streaming) | Compares `.call()` with `.stream()` via SSE, shows tokens and latency |
| 2 | Provider switching | Portable Model API | The same prompt on Ollama, OpenAI and Anthropic side by side |
| 3 | Prompts and templates | Prompt Templates | Template editor with variables; system prompt versus user |
| 4 | Structured output | Structured Output | "Extract the data from this brokerage note" → Java `record`, showing the JSON and the object |
| 5 | Multimodal | Multimodality | Upload an image (receipt, chart) and ask a question about it |
| 6 | Tools | Tool Calling | Tools `consultarCotacao`, `posicaoCliente`; timeline of which tools the model called |
| 7 | Many tools | **Tool Search** (new) | Registers more than 50 tools and shows which ones the model discovered and used |
| 8 | Human approval | **Tool Call Confirmation** (new) | The `emitirOrdem` tool asks for an "Approve" button in the UI before running |
| 9 | Conversations | **Session API** (replaces ChatMemory from 1.x) | List of sessions, append-only event log, compaction and recall visible, persisted via JDBC |
| 10 | Advisors | Advisors | Turns advisors on and off and shows the request and the response before and after each one |
| 11 | Ingestion (ETL) | Document Readers and ETL | Upload a PDF, DOCX or HTML, shows chunks and metadata |
| 12 | RAG | Modular RAG + Vector Store | Questions about regulations; shows the retrieved snippets, the scores and the metadata filter (SQL-like syntax) |
| 13 | Semantic cache | **Semantic Caching** (new) | Asks two similar questions and shows the cache hit and the saved call |
| 14 | Embeddings | Embedding Model | Visualizes the similarity between sentences (heatmap) |
| 15 | Image and audio | Image, TTS, Transcription | Generates an image, turns text into audio and transcribes an uploaded audio |
| 16 | Moderation and guardrails | Moderation + Resilience and Safety | Tests forbidden inputs, retry and guardrails blocking content |
| 17 | Decision | **Decision** (new) | Explore through the reference doc what it solves and build a case, for example classifying a support ticket |
| 18 | Agents | Workflow patterns | Chain, routing, parallelization and evaluator-optimizer with the same domain |
| 19 | MCP client | MCP Boot Starters | Connects to external MCP servers (filesystem, GitHub) and uses their tools |
| 20 | MCP server | MCP Java Annotations | Exposes the Lab's tools as an MCP server for Claude Desktop or IntelliJ to consume |
| 21 | Observability | Observability | Dashboard with traces from the ChatClient, advisors and tool calls (Micrometer + Grafana/Tempo) |
| 22 | Evaluation | Evaluation and Testing | Battery of questions with relevance and hallucination evaluators, plus Testcontainers tests |



In each screen, I suggest a **"Code"** tab with the Java snippet that runs there and a **"Difference from 1.x"** tab. Over time, that second tab becomes your own migration guide, and it helps a lot with ChatMemory → Session.



### Suggested stack



- **Backend:** Spring Boot 4.2 + Spring AI 2.1.1-SNAPSHOT, Java 21 or 25, Spring MVC with SSE for streaming. One Maven module per group of features (`lab-chat`, `lab-tools`, `lab-rag`, `lab-mcp`…) helps you see which starters each one pulls in.
- **Frontend:** Angular, which you already use, or Thymeleaf + HTMX if you want to stay 100% in Java.
- **Models:** local Ollama as the default (zero cost, e.g. `qwen3`, `llama3.x`, `nomic-embed-text`). A `cloud` profile turns on OpenAI or Anthropic to compare.
- **Data:** PostgreSQL + PGVector (vector store and the Session JDBC in the same database). Redis as a second option for vector store and cache.
- **Local infra:** Spring Boot support for Docker Compose (brings up Postgres, Ollama and Grafana on its own) and Testcontainers in the tests.



### Study order



1. **Fundamentals:** modules 1 to 5 (ChatClient, providers, prompts, structured output).
2. **Tools and state:** 6 to 10 (tool calling, Tool Search, confirmation, Session API, advisors).
3. **Data:** 11 to 14 (ETL, RAG, semantic cache, embeddings).
4. **Integration:** 18 to 20 (agents and MCP as client and server).
5. **Production:** 16, 21 and 22 (guardrails, observability, evaluation).
6. **Final project:** an agent that combines RAG, tools with confirmation, Session and MCP in the same domain.



Modules 15 (image and audio) and 17 (Decision) were not in the study order, so I put 15 in phase 1 and 17 in phase 4. If you like, the next step is to set up the project skeleton with this groupId and artifactId.
