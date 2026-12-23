package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.core.dominio.Cliente;
import com.gervasiodbjr.springailab.core.dominio.DadosSinteticos;
import com.gervasiodbjr.springailab.core.dominio.Fundo;
import com.gervasiodbjr.springailab.core.dominio.Posicao;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;

/**
 * Módulo 6 — as ferramentas da Lab DTVM, declaradas com {@code @Tool}.
 * <p>
 * Cada método vira uma {@code ToolCallback} ({@code ToolCallbacks.from(objeto)}): o nome, a descrição e o JSON Schema
 * dos parâmetros saem da anotação e da assinatura, e o retorno é serializado em JSON para o modelo. É o texto de
 * {@code description} que o modelo lê para decidir se chama a ferramenta, então ele faz parte do prompt.
 * Exceção lançada pelo método não derruba a conversa: o Spring AI devolve a mensagem ao modelo como resultado da
 * ferramenta, e ele pode se corrigir.
 */
public class FerramentasLab {

    /** Chave do {@link ToolContext} com o cliente logado: dado do app que o modelo nunca vê. */
    public static final String CODIGO_CLIENTE = "codigoCliente";

    /** Dia das cotas sintéticas. */
    static final String DATA_REFERENCIA = "2026-12-16";

    @Tool(name = "listarFundos", description = """
            Lista os fundos administrados pela Lab DTVM, com CNPJ, nome, classe e patrimônio líquido. \
            Use para descobrir quais fundos existem ou comparar fundos entre si.""")
    public List<ResumoFundo> listarFundos() {
        return DadosSinteticos.FUNDOS.stream()
                .map(f -> new ResumoFundo(f.cnpj(), f.nome(), f.classe(), f.patrimonioLiquido()))
                .toList();
    }

    @Tool(name = "consultarCotacao", description = """
            Consulta o valor da cota de um fundo da Lab DTVM na data de referência mais recente.""")
    public Cotacao consultarCotacao(
            @ToolParam(description = "CNPJ do fundo (00.000.000/0000-00) ou o nome, inteiro ou em parte") String fundo) {
        Fundo achado = DadosSinteticos.FUNDOS.stream()
                .filter(f -> f.cnpj().equals(fundo.strip())
                             || f.nome().toLowerCase(Locale.ROOT).contains(fundo.strip().toLowerCase(Locale.ROOT)))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(Idioma.t(
                        "Fundo não encontrado: " + fundo + ". Fundos existentes: " + nomesDosFundos(),
                        "Fund not found: " + fundo + ". Existing funds: " + nomesDosFundos())));
        return new Cotacao(achado.cnpj(), achado.nome(), achado.valorCota(), DATA_REFERENCIA);
    }

    @Tool(name = "posicaoCliente", description = """
            Devolve a posição de um cliente (cotista): fundos em que investe, quantidade de cotas, saldo de \
            cada fundo e saldo total em reais.""")
    public PosicaoCliente posicaoCliente(
            @ToolParam(description = "Código do cliente, por exemplo C001") String codigoCliente) {
        return montarPosicao(codigoCliente);
    }

    /**
     * Sem parâmetros para o modelo: o código do cliente vem do {@link ToolContext}, preenchido pelo app com
     * {@code .toolContext(Map.of(...))}. O modelo não vê esse valor e não pode trocá-lo.
     */
    @Tool(name = "minhaPosicao", description = """
            Devolve a posição do cliente que está logado no app (fundos, cotas, saldo de cada fundo e saldo \
            total). Use quando a pergunta for sobre "meu saldo", "minhas aplicações" e semelhantes.""")
    public PosicaoCliente minhaPosicao(ToolContext contexto) {
        Object codigo = contexto == null ? null : contexto.getContext().get(CODIGO_CLIENTE);
        if (codigo == null) {
            throw new IllegalStateException(Idioma.t("Não há cliente logado nesta sessão.",
                    "There is no logged-in client in this session."));
        }
        return montarPosicao(codigo.toString());
    }

    private static PosicaoCliente montarPosicao(String codigoCliente) {
        String codigo = codigoCliente.strip().toUpperCase(Locale.ROOT);
        Cliente cliente = DadosSinteticos.CLIENTES.stream()
                .filter(c -> c.codigo().equals(codigo))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(Idioma.t(
                        "Cliente não encontrado: " + codigoCliente + ". Clientes existentes: "
                                + DadosSinteticos.CLIENTES.stream().map(Cliente::codigo).toList(),
                        "Client not found: " + codigoCliente + ". Existing clients: "
                                + DadosSinteticos.CLIENTES.stream().map(Cliente::codigo).toList())));
        List<ItemPosicao> itens = DadosSinteticos.posicoesDoCliente(codigo).stream().map(FerramentasLab::item).toList();
        BigDecimal total = itens.stream().map(ItemPosicao::saldo).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PosicaoCliente(cliente.codigo(), cliente.nome(), cliente.perfilInvestidor(), itens, total);
    }

    private static ItemPosicao item(Posicao posicao) {
        Fundo fundo = DadosSinteticos.fundo(posicao.cnpjFundo()).orElseThrow();
        BigDecimal saldo = posicao.quantidadeCotas().multiply(fundo.valorCota()).setScale(2, RoundingMode.HALF_EVEN);
        return new ItemPosicao(fundo.cnpj(), fundo.nome(), posicao.quantidadeCotas(), fundo.valorCota(), saldo);
    }

    private static List<String> nomesDosFundos() {
        return DadosSinteticos.FUNDOS.stream().map(Fundo::nome).toList();
    }

    public record ResumoFundo(String cnpj, String nome, String classe, BigDecimal patrimonioLiquido) {
    }

    public record Cotacao(String cnpj, String fundo, BigDecimal valorCota, String dataReferencia) {
    }

    public record ItemPosicao(String cnpj, String fundo, BigDecimal cotas, BigDecimal valorCota, BigDecimal saldo) {
    }

    public record PosicaoCliente(String codigoCliente, String nome, String perfil, List<ItemPosicao> posicoes,
                                 BigDecimal saldoTotal) {
    }
}
