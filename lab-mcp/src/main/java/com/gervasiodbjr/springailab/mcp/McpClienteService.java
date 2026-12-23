package com.gervasiodbjr.springailab.mcp;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.ferramentas.GravadorFerramentas;
import com.gervasiodbjr.springailab.ferramentas.GravadorFerramentas.ChamadaFerramenta;
import com.gervasiodbjr.springailab.mcp.LabMcpProperties.Conexao;
import com.gervasiodbjr.springailab.mcp.LabMcpProperties.Tipo;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.context.SmartLifecycle;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Módulo 19 — MCP client.
 * <p>
 * Um {@link McpSyncClient} fala o protocolo MCP com um servidor, por um de dois transportes: <b>stdio</b> (o Lab
 * sobe o servidor como processo filho, como o {@code npx @modelcontextprotocol/server-filesystem}) ou
 * <b>Streamable HTTP</b> (um endpoint, como o do módulo 20). Depois do handshake ({@code initialize}), o cliente
 * lista as primitivas do servidor (tools, resources e prompts) e chama as tools.
 * <p>
 * Para o modelo usar as tools de um servidor MCP, o {@link SyncMcpToolCallbackProvider} do Spring AI as converte em
 * {@link ToolCallback}s, as mesmas do módulo 6: o resto do fluxo (o {@code ChatClient}, o laço de tool calling) não
 * sabe que a ferramenta mora noutro processo. Por isso o Lab as embrulha no mesmo {@link GravadorFerramentas}.
 * <p>
 * As conexões abrem sob demanda e ficam em cache até {@link #desconectar}.
 */
@Service
public class McpClienteService implements SmartLifecycle {

    static final int MAX_TOKENS = 2048;

    /** O prompt de sistema da conversa; método, não constante, para resolver o idioma da requisição. */
    static String system() {
        return Idioma.t("""
                Você é o assistente da Lab DTVM, uma administradora de fundos fictícia. Use as ferramentas \
                disponíveis para buscar os dados: não invente. Se nenhuma ferramenta resolver, diga isso. \
                Responda em português, de forma curta.""", """
                You are the assistant of Lab DTVM, a fictitious fund administrator. Use the available tools to fetch \
                the data: do not invent. If no tool solves it, say so. Answer in English, briefly.""");
    }

    private final LabMcpProperties propriedades;
    private final ProvedoresIA provedores;
    private final Environment ambiente;
    private final Map<String, McpSyncClient> abertos = new ConcurrentHashMap<>();

    public McpClienteService(LabMcpProperties propriedades, ProvedoresIA provedores, Environment ambiente) {
        this.propriedades = propriedades;
        this.provedores = provedores;
        this.ambiente = ambiente;
    }

    // ------------------------------------------------------------------------------------------------------
    // O que a tela mostra
    // ------------------------------------------------------------------------------------------------------

    public record ConexaoInfo(String id, String nome, Tipo tipo, String descricao, String destino,
                              boolean disponivel, String motivo, boolean conectada) {
    }

    public record FerramentaInfo(String nome, String titulo, String descricao, String schema, boolean somenteLeitura,
                                 boolean destrutiva) {
    }

    public record RecursoInfo(String uri, String nome, String descricao, String mimeType) {
    }

    public record PromptInfo(String nome, String descricao, List<String> argumentos) {
    }

    public record Inspecao(ConexaoInfo conexao, String servidor, String versao, String instrucoes,
                           List<FerramentaInfo> ferramentas, List<RecursoInfo> recursos, List<PromptInfo> prompts,
                           long ms) {
    }

    public record ResultadoFerramenta(String ferramenta, String argumentos, String saida, boolean erro, long ms) {
    }

    public record Conversa(String resposta, long ms, Integer tokens, List<String> registradas,
                           List<ChamadaFerramenta> chamadas, List<String> avisos) {
    }

    public List<ConexaoInfo> conexoes() {
        return propriedades.conexoes().keySet().stream().map(this::info).toList();
    }

    public ConexaoInfo info(String id) {
        Conexao c = conexao(id);
        return new ConexaoInfo(id, StringUtils.hasText(c.nome()) ? c.nome() : id, c.tipo(), c.descricao(),
                destino(c), c.disponivel(), c.motivoIndisponivel(), abertos.containsKey(id));
    }

    // ------------------------------------------------------------------------------------------------------
    // Conectar e inspecionar
    // ------------------------------------------------------------------------------------------------------

    /** Conecta (se preciso), faz o handshake e lista tools, resources e prompts do servidor. */
    public Inspecao inspecionar(String id) {
        long inicio = System.nanoTime();
        McpSyncClient client = abrir(id);
        McpSchema.Implementation servidor = client.getServerInfo();
        McpSchema.ServerCapabilities capacidades = client.getServerCapabilities();

        List<FerramentaInfo> ferramentas = capacidades != null && capacidades.tools() != null
                ? client.listTools().tools().stream().map(McpClienteService::ferramenta).toList() : List.of();
        List<RecursoInfo> recursos = capacidades != null && capacidades.resources() != null
                ? client.listResources().resources().stream()
                        .map(r -> new RecursoInfo(r.uri(), r.name(), r.description(), r.mimeType())).toList()
                : List.of();
        List<PromptInfo> prompts = capacidades != null && capacidades.prompts() != null
                ? client.listPrompts().prompts().stream()
                        .map(p -> new PromptInfo(p.name(), p.description(), p.arguments() == null ? List.of()
                                : p.arguments().stream().map(a -> a.name()
                                        + (Boolean.TRUE.equals(a.required())
                                                ? Idioma.t(" (obrigatório)", " (required)") : "")).toList()))
                        .toList()
                : List.of();
        return new Inspecao(info(id), servidor == null ? "?" : servidor.name(),
                servidor == null ? "?" : servidor.version(), client.getServerInstructions(), ferramentas, recursos,
                prompts, (System.nanoTime() - inicio) / 1_000_000);
    }

    /** Lê o conteúdo de um resource pelo URI. */
    public String lerRecurso(String id, String uri) {
        McpSchema.ReadResourceResult resultado = abrir(id).readResource(new McpSchema.ReadResourceRequest(uri));
        return resultado.contents().stream()
                .map(c -> c instanceof McpSchema.TextResourceContents texto ? texto.text() : "[binário: " + c.mimeType() + "]")
                .reduce((a, b) -> a + "\n" + b).orElse("");
    }

    /** {@code tools/call} direto, sem modelo: é o que o Spring AI faz por baixo quando o modelo pede a ferramenta. */
    public ResultadoFerramenta chamarFerramenta(String id, String ferramenta, String argumentosJson) {
        if (!StringUtils.hasText(ferramenta)) {
            throw new IllegalArgumentException(Idioma.t("Escolha a ferramenta.", "Choose the tool."));
        }
        Map<String, Object> argumentos = argumentos(argumentosJson);
        long inicio = System.nanoTime();
        McpSchema.CallToolResult resultado = abrir(id).callTool(new McpSchema.CallToolRequest(ferramenta, argumentos));
        String saida = resultado.content().stream()
                .map(c -> c instanceof McpSchema.TextContent texto ? texto.text() : c.getClass().getSimpleName())
                .reduce((a, b) -> a + "\n" + b).orElse("");
        return new ResultadoFerramenta(ferramenta, String.valueOf(argumentos), saida,
                Boolean.TRUE.equals(resultado.isError()), (System.nanoTime() - inicio) / 1_000_000);
    }

    public void desconectar(String id) {
        conexao(id);
        McpSyncClient client = abertos.remove(id);
        if (client != null) {
            client.closeGracefully();
        }
    }

    // O cliente Streamable HTTP mantém um GET aberto no servidor. Se a conexão for do app para ele mesmo (lab-local),
    // o encerramento graceful do Tomcat esperaria essa requisição "ativa" para sempre. Por isso as conexões fecham
    // num SmartLifecycle de fase máxima, que para antes do servidor web, e não num @PreDestroy (depois dele).

    private volatile boolean rodando;

    @Override
    public void start() {
        rodando = true;
    }

    @Override
    public void stop() {
        rodando = false;
        abertos.values().forEach(McpSyncClient::close);
        abertos.clear();
    }

    @Override
    public boolean isRunning() {
        return rodando;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }

    // ------------------------------------------------------------------------------------------------------
    // O modelo usando as tools do servidor
    // ------------------------------------------------------------------------------------------------------

    /**
     * Pergunta ao modelo com as tools do servidor MCP. {@code permitidas} são os nomes (do servidor) que o modelo
     * pode chamar; o resto não é registrado. É o princípio do menor privilégio: um servidor MCP de terceiros
     * costuma oferecer mais do que o seu caso precisa.
     */
    public Conversa conversar(String provedor, String modelo, String id, String pergunta, Set<String> permitidas) {
        if (!StringUtils.hasText(pergunta)) {
            throw new IllegalArgumentException(Idioma.t("Escreva a pergunta.", "Write the question."));
        }
        GravadorFerramentas gravador = new GravadorFerramentas();
        List<String> avisos = new ArrayList<>();

        List<ToolCallback> callbacks = ferramentas(id, permitidas).stream().map(gravador::embrulhar).toList();
        if (callbacks.isEmpty()) {
            avisos.add(Idioma.t("Nenhuma ferramenta registrada: o modelo respondeu só com o que sabe.",
                    "No tool registered: the model answered only with what it knows."));
        }

        long inicio = System.nanoTime();
        var spec = provedores.chatClientBuilder(provedor, modelo).build().prompt()
                .system(system())
                .user(pergunta)
                .options(provedores.opcoes(provedor, null, MAX_TOKENS));
        if (!callbacks.isEmpty()) {
            spec = spec.toolCallbacks(callbacks);
        }
        ChatResponse resposta = spec.call().chatResponse();
        long ms = (System.nanoTime() - inicio) / 1_000_000;

        List<ChamadaFerramenta> chamadas = gravador.chamadas();
        if (!callbacks.isEmpty() && chamadas.isEmpty()) {
            avisos.add(Idioma.t("O modelo não chamou nenhuma ferramenta. Modelos pequenos às vezes ignoram as tools; tente um "
                    + "modelo maior ou pergunte de forma mais direta.",
                    "The model did not call any tool. Small models sometimes ignore tools; try a larger model or ask "
                    + "more directly."));
        }
        String texto = resposta == null || resposta.getResult() == null ? ""
                : String.valueOf(resposta.getResult().getOutput().getText());
        Integer tokens = resposta == null || resposta.getMetadata() == null || resposta.getMetadata().getUsage() == null
                || resposta.getMetadata().getUsage().getTotalTokens() == 0 ? null
                : resposta.getMetadata().getUsage().getTotalTokens();
        return new Conversa(texto, ms, tokens,
                callbacks.stream().map(cb -> cb.getToolDefinition().name()).toList(), chamadas, avisos);
    }

    /**
     * As tools do servidor como {@link ToolCallback}s, prontas para qualquer ChatClient (o agente do módulo 23 as
     * usa assim). {@code permitidas} vazio libera todas.
     */
    public List<ToolCallback> ferramentas(String id, Set<String> permitidas) {
        McpSyncClient client = abrir(id);
        return Arrays.stream(new SyncMcpToolCallbackProvider(client).getToolCallbacks())
                .filter(cb -> permitidas.isEmpty() || permitidas.stream()
                        .anyMatch(nome -> nomeBate(cb.getToolDefinition().name(), nome)))
                .toList();
    }

    /** O Spring AI prefixa o nome da tool com o da conexão ({@code spring_ai_mcp_client_...}): compara pelo final. */
    static boolean nomeBate(String nomeNoModelo, String nomeDoServidor) {
        String normalizado = nomeDoServidor.replace('-', '_');
        return nomeNoModelo.equals(nomeDoServidor) || nomeNoModelo.equals(normalizado)
                || nomeNoModelo.endsWith("_" + normalizado);
    }

    // ------------------------------------------------------------------------------------------------------
    // Abrir a conexão
    // ------------------------------------------------------------------------------------------------------

    private McpSyncClient abrir(String id) {
        Conexao conexao = conexao(id);
        if (!conexao.disponivel()) {
            throw new IllegalStateException(Idioma.t("Conexão ", "Connection ") + id
                    + Idioma.t(" indisponível: ", " unavailable: ") + conexao.motivoIndisponivel());
        }
        McpSyncClient existente = abertos.get(id);
        if (existente != null) {
            return existente;
        }
        synchronized (abertos) {
            existente = abertos.get(id);
            if (existente != null) {
                return existente;
            }
            McpSyncClient client = McpClient.sync(transporte(conexao))
                    .clientInfo(new McpSchema.Implementation("spring-ai-lab", "0.1.0"))
                    .requestTimeout(Duration.ofSeconds(conexao.tipo() == Tipo.STDIO ? 60 : 20))
                    .initializationTimeout(Duration.ofSeconds(conexao.tipo() == Tipo.STDIO ? 90 : 20))
                    .build();
            try {
                client.initialize();
            } catch (RuntimeException e) {
                client.close();
                throw new IllegalStateException(Idioma.t("Não foi possível conectar a ", "Could not connect to ") + id
                        + " (" + destino(conexao) + "): " + e.getMessage(), e);
            }
            abertos.put(id, client);
            return client;
        }
    }

    private McpClientTransport transporte(Conexao conexao) {
        return switch (conexao.tipo()) {
            case STDIO -> {
                if (!StringUtils.hasText(conexao.comando())) {
                    throw new IllegalStateException(Idioma.t("Conexão stdio sem comando em lab.mcp.conexoes.*.comando.",
                            "stdio connection without a command in lab.mcp.conexoes.*.comando."));
                }
                ServerParameters parametros = ServerParameters.builder(conexao.comando())
                        .args(conexao.args()).env(conexao.env()).build();
                yield new StdioClientTransport(parametros, McpJsonDefaults.getMapper());
            }
            case HTTP -> HttpClientStreamableHttpTransport.builder(urlBase(conexao))
                    .endpoint(StringUtils.hasText(conexao.endpoint()) ? conexao.endpoint() : "/mcp")
                    .build();
        };
    }

    private String urlBase(Conexao conexao) {
        String porta = ambiente.getProperty("local.server.port", ambiente.getProperty("server.port", "8090"));
        return conexao.url().replace("{porta}", porta);
    }

    private String destino(Conexao c) {
        return c.tipo() == Tipo.STDIO ? (c.comando() + " " + String.join(" ", c.args())).strip()
                : urlBase(c) + (StringUtils.hasText(c.endpoint()) ? c.endpoint() : "/mcp");
    }

    private Conexao conexao(String id) {
        Conexao conexao = id == null ? null : propriedades.conexoes().get(id);
        if (conexao == null) {
            throw new IllegalArgumentException(Idioma.t("Conexão não configurada em lab.mcp.conexoes: ",
                    "Connection not configured in lab.mcp.conexoes: ") + id);
        }
        return conexao;
    }

    private static FerramentaInfo ferramenta(McpSchema.Tool tool) {
        McpSchema.ToolAnnotations notas = tool.annotations();
        String schema;
        try {
            schema = McpJsonDefaults.getMapper().writeValueAsString(tool.inputSchema());
        } catch (Exception e) {
            schema = String.valueOf(tool.inputSchema());
        }
        return new FerramentaInfo(tool.name(), notas != null && notas.title() != null ? notas.title() : tool.title(),
                tool.description(), schema, notas != null && Boolean.TRUE.equals(notas.readOnlyHint()),
                notas != null && Boolean.TRUE.equals(notas.destructiveHint()));
    }

    private static Map<String, Object> argumentos(String json) {
        if (!StringUtils.hasText(json)) {
            return new LinkedHashMap<>();
        }
        try {
            return McpJsonDefaults.getMapper().readValue(json, new io.modelcontextprotocol.json.TypeRef<>() {
            });
        } catch (Exception e) {
            throw new IllegalArgumentException(Idioma.t("Os argumentos precisam ser um objeto JSON, por exemplo "
                    + "{\"fundo\": \"Multimercado\"}.",
                    "The arguments must be a JSON object, for example {\"fundo\": \"Multimercado\"}."));
        }
    }
}
