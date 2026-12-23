package com.gervasiodbjr.springailab.mcp;

import com.gervasiodbjr.springailab.core.dominio.DadosSinteticos;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.ferramentas.FerramentasLab;
import com.gervasiodbjr.springailab.ferramentas.FerramentasLab.Cotacao;
import com.gervasiodbjr.springailab.ferramentas.FerramentasLab.PosicaoCliente;
import com.gervasiodbjr.springailab.ferramentas.FerramentasLab.ResumoFundo;
import org.springframework.ai.mcp.annotation.McpArg;
import org.springframework.ai.mcp.annotation.McpPrompt;
import org.springframework.ai.mcp.annotation.McpResource;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Módulo 20 — MCP server.
 * <p>
 * O Lab vira um servidor MCP: o starter {@code spring-ai-starter-mcp-server-webmvc} procura beans com métodos
 * {@code @McpTool}, {@code @McpResource} e {@code @McpPrompt} e os registra no servidor, que fala Streamable HTTP em
 * {@code /mcp}. Qualquer cliente MCP (Claude Desktop, IntelliJ, Claude Code, o módulo 19) enxerga as mesmas três
 * primitivas:
 * <ul>
 *     <li><b>tools</b>: o modelo decide chamar (as do módulo 6, aqui por MCP);</li>
 *     <li><b>resources</b>: dados que o cliente lê e anexa à conversa (a aplicação decide);</li>
 *     <li><b>prompts</b>: modelos de mensagem que o usuário escolhe (o usuário decide).</li>
 * </ul>
 * As tools delegam à {@link FerramentasLab} do módulo 6: a lógica é uma só e há duas formas de oferecê-la, por
 * {@code @Tool} (dentro do app) e por {@code @McpTool} (para fora). Todas só leem dados sintéticos, e a anotação
 * {@code readOnlyHint} avisa isso aos clientes.
 */
@Component
public class ServidorMcpLab {

    private final FerramentasLab ferramentas = new FerramentasLab();

    @McpTool(name = "listarFundos", description = """
            Lista os fundos administrados pela Lab DTVM, com CNPJ, nome, classe e patrimônio líquido.""",
            annotations = @McpTool.McpAnnotations(title = "Listar fundos", readOnlyHint = true))
    public List<ResumoFundo> listarFundos() {
        return ferramentas.listarFundos();
    }

    @McpTool(name = "consultarCotacao", description = """
            Consulta o valor da cota de um fundo da Lab DTVM na data de referência mais recente.""",
            annotations = @McpTool.McpAnnotations(title = "Consultar cotação", readOnlyHint = true))
    public Cotacao consultarCotacao(
            @McpToolParam(description = "CNPJ do fundo (00.000.000/0000-00) ou o nome, inteiro ou em parte",
                    required = true) String fundo) {
        return ferramentas.consultarCotacao(fundo);
    }

    @McpTool(name = "posicaoCliente", description = """
            Devolve a posição de um cliente (cotista): fundos, quantidade de cotas, saldo de cada fundo e saldo total.""",
            annotations = @McpTool.McpAnnotations(title = "Posição do cliente", readOnlyHint = true))
    public PosicaoCliente posicaoCliente(
            @McpToolParam(description = "Código do cliente, por exemplo C001", required = true) String codigoCliente) {
        return ferramentas.posicaoCliente(codigoCliente);
    }

    @McpResource(uri = "lab://clientes", name = "clientes", mimeType = "text/plain", description = """
            Os códigos e nomes dos clientes sintéticos da Lab DTVM, para o cliente MCP anexar à conversa.""")
    public String clientes() {
        return DadosSinteticos.CLIENTES.stream()
                .map(c -> c.codigo() + " — " + c.nome() + " (" + c.perfilInvestidor() + ")")
                .collect(Collectors.joining("\n"));
    }

    @McpPrompt(name = "responder-cotista", description = """
            Pede a resposta a uma mensagem de cotista no tom da Lab DTVM, sem prometer prazo nem rentabilidade.""")
    public String responderCotista(
            @McpArg(name = "mensagem", description = "O texto da mensagem do cotista", required = true) String mensagem) {
        return Idioma.t("""
                Você é do atendimento da Lab DTVM, uma administradora de fundos fictícia. Responda em português, \
                em até 120 palavras, de forma cordial e com o próximo passo concreto. Não prometa prazo nem \
                rentabilidade e não invente dados. Use as ferramentas disponíveis para consultar cotas e posições.

                Mensagem do cotista:
                %s""", """
                You work in customer service at Lab DTVM, a fictitious fund administrator. Answer in English, \
                in up to 120 words, warmly and with the next concrete step. Do not promise deadlines or returns \
                and do not invent data. Use the available tools to look up fund units and positions.

                Unitholder message:
                %s""").formatted(mensagem);
    }
}
