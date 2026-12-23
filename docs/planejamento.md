[Português](planejamento.md) | [English](planejamento.en.md)

A branch `main` do spring-ai está na versão **2.1.1-SNAPSHOT** e pede **Spring Boot 4.2.x** (o `pom.xml` usa o Boot 4.2.0). Por ser snapshot, essa versão não está no Maven Central normal. Você tem duas formas de usar: baixar do repositório de snapshots ou compilar o código você mesmo.



### Opção 1 — Usar o repositório de snapshots (recomendado)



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
  <!-- escolha o provedor: openai, anthropic, ollama, bedrock... -->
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



**Cuidados:**



- Se o seu `~/.m2/settings.xml` tiver um `<mirror>` com `<mirrorOf>*</mirrorOf>` (comum com Nexus ou Artifactory de empresa), ele vai interceptar os snapshots. Mude para `*,!central-portal-snapshots,!spring-snapshots` ou crie um proxy desses repositórios no Nexus.
- Os snapshots mudam todo dia. Use `mvn -U clean package` para forçar a atualização, e não use snapshot em produção.



### Opção 2 — Compilar a partir do código



O README dá esse caminho para quem quer a versão mais recente:



```
git clone https://github.com/spring-projects/spring-ai.git
cd spring-ai
./mvnw clean install -DskipTests   # sem -DskipTests roda todos os testes (demora)
```



Isso instala a `2.1.1-SNAPSHOT` no seu `~/.m2` local. A partir daí você só precisa do BOM e dos starters, sem os repositórios remotos.



### Como usar



`application.properties`:



```
spring.ai.openai.api-key=${OPENAI_API_KEY}
```



Um controller mínimo, igual ao do README:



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



Para rodar com um modelo local, sem chave de API, troque o starter por `spring-ai-starter-model-ollama` e configure `spring.ai.ollama.base-url`.



Se você vem da 1.x, leia as **Upgrade notes** citadas no README antes. Da 1.x para a 2.x mudaram o Boot (3.5 → 4.x) e várias APIs, como Memory, que agora é a Session API.



há 49 min.



Dê sugestões de um sistema web para estudo e exploração dos recursos do spring-ai 2.1.1-SNAPSHOT (recursos antigos e novos, mas já na forma como a nova versão implementa)



há 44 min.



Aqui vão três formas de montar o sistema e, depois, a que eu recomendo, com um módulo para cada recurso. Os nomes dos recursos vêm do README da `main` (2.1.1-SNAPSHOT). Os nomes exatos de classes e métodos de recursos novos, como a Session API, Tool Search, Decision e Semantic Caching, ainda podem mudar no snapshot. Confira na reference doc antes de codar.



### Três formatos possíveis



**1\. "Spring AI Lab": um playground com um módulo por recurso.** É uma aplicação web com menu lateral. Cada tela demonstra um recurso, mostra o código Java que a sustenta e deixa você mudar os parâmetros (modelo, temperatura, advisors ligados ou desligados). É o melhor formato para estudo sistemático.



**2\. Um produto único que usa tudo.** Por exemplo, um "Assistente de Operações de Fundos": um chat que responde sobre regulamentos de fundos (RAG sobre PDFs da CVM 175), consulta posições por tool calling, extrai dados de documentos em POJOs e expõe tudo como servidor MCP. É mais realista, mas os recursos ficam misturados e fica mais difícil isolar cada um.



**3\. Um híbrido (o que eu recomendo).** É o Lab do formato 1, mas todos os módulos usam o mesmo domínio fictício: uma corretora ou administradora de fundos, com dados sintéticos. Você estuda cada recurso isolado e, no fim, junta tudo num agente que usa todos.



### O Lab híbrido, módulo a módulo



| \# | Módulo (tela) | Recurso do 2.1.x | O que a tela faz |
| --- | --- | --- | --- |
| 1 | Chat básico | `ChatClient` (sync e streaming) | Compara `.call()` com `.stream()` via SSE, mostra tokens e latência |
| 2 | Troca de provedor | Portable Model API | O mesmo prompt em Ollama, OpenAI e Anthropic lado a lado |
| 3 | Prompts e templates | Prompt Templates | Editor de template com variáveis; system prompt versus user |
| 4 | Saída estruturada | Structured Output | "Extraia os dados desta nota de corretagem" → `record` Java, mostrando o JSON e o objeto |
| 5 | Multimodal | Multimodality | Upload de imagem (comprovante, gráfico) e pergunta sobre ela |
| 6 | Ferramentas | Tool Calling | Tools `consultarCotacao`, `posicaoCliente`; timeline de quais tools o modelo chamou |
| 7 | Muitas ferramentas | **Tool Search** (novo) | Registra mais de 50 tools e mostra quais o modelo descobriu e usou |
| 8 | Aprovação humana | **Tool Call Confirmation**(novo) | A tool `emitirOrdem` pede um botão "Aprovar" na UI antes de executar |
| 9 | Conversas | **Session API** (substitui o ChatMemory da 1.x) | Lista de sessões, log de eventos append-only, compaction e recall visíveis, persistido por JDBC |
| 10 | Advisors | Advisors | Liga e desliga advisors e mostra o request e o response antes e depois de cada um |
| 11 | Ingestão (ETL) | Document Readers e ETL | Upload de PDF, DOCX ou HTML, mostra chunks e metadados |
| 12 | RAG | RAG modular + Vector Store | Perguntas sobre regulamentos; mostra os trechos recuperados, os scores e o filtro de metadados (sintaxe SQL-like) |
| 13 | Cache semântico | **Semantic Caching** (novo) | Faz duas perguntas parecidas e mostra o hit no cache e a economia de chamada |
| 14 | Embeddings | Embedding Model | Visualiza a similaridade entre frases (heatmap) |
| 15 | Imagem e áudio | Image, TTS, Transcription | Gera imagem, transforma texto em áudio e transcreve um áudio enviado |
| 16 | Moderação e guardrails | Moderation + Resilience and Safety | Testa entradas proibidas, retry e guardrails bloqueando conteúdo |
| 17 | Decision | **Decision** (novo) | Explore pela reference doc o que ele resolve e monte um caso, por exemplo classificar um ticket de suporte |
| 18 | Agentes | Workflow patterns | Chain, routing, parallelization e evaluator-optimizer com o mesmo domínio |
| 19 | MCP client | MCP Boot Starters | Conecta a servidores MCP externos (filesystem, GitHub) e usa as tools deles |
| 20 | MCP server | MCP Java Annotations | Expõe as tools do Lab como servidor MCP para o Claude Desktop ou o IntelliJ consumirem |
| 21 | Observabilidade | Observability | Dashboard com traces do ChatClient, advisors e tool calls (Micrometer + Grafana/Tempo) |
| 22 | Avaliação | Evaluation and Testing | Bateria de perguntas com os evaluators de relevância e alucinação, mais testes com Testcontainers |



Em cada tela, sugiro uma aba **"Código"** com o trecho Java que roda ali e uma aba **"Diferença da 1.x"**. Essa segunda aba vira, com o tempo, o seu próprio guia de migração, e ajuda muito em ChatMemory → Session.



### Stack sugerida



- **Backend:** Spring Boot 4.2 + Spring AI 2.1.1-SNAPSHOT, Java 21 ou 25, Spring MVC com SSE para streaming. Um módulo Maven por grupo de recursos (`lab-chat`, `lab-tools`, `lab-rag`, `lab-mcp`…) ajuda a ver quais starters cada um puxa.
- **Frontend:** Angular, que você já usa, ou Thymeleaf + HTMX se quiser ficar 100% em Java.
- **Modelos:** Ollama local como padrão (custo zero, ex.: `qwen3`, `llama3.x`, `nomic-embed-text`). Um perfil `cloud`liga OpenAI ou Anthropic para comparar.
- **Dados:** PostgreSQL + PGVector (vector store e JDBC da Session no mesmo banco). Redis como segunda opção de vector store e cache.
- **Infra local:** suporte do Spring Boot a Docker Compose (sobe Postgres, Ollama e Grafana sozinho) e Testcontainers nos testes.



### Ordem de estudo



1. **Fundamentos:** módulos 1 a 5 (ChatClient, provedores, prompts, saída estruturada).
2. **Ferramentas e estado:** 6 a 10 (tool calling, Tool Search, confirmação, Session API, advisors).
3. **Dados:** 11 a 14 (ETL, RAG, cache semântico, embeddings).
4. **Integração:** 18 a 20 (agentes e MCP como cliente e servidor).
5. **Produção:** 16, 21 e 22 (guardrails, observabilidade, avaliação).
6. **Projeto final:** um agente que junta RAG, tools com confirmação, Session e MCP no mesmo domínio.



Os módulos 15 (imagem e áudio) e 17 (Decision) não estavam na ordem de estudo, então coloquei o 15 na fase 1 e o 17 na fase 4. Se quiser, o próximo passo é montar o esqueleto do projeto com esse groupId e artifactId.