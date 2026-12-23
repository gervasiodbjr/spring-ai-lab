package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.core.dominio.Cliente;
import com.gervasiodbjr.springailab.core.dominio.DadosSinteticos;
import com.gervasiodbjr.springailab.core.dominio.Fundo;
import com.gervasiodbjr.springailab.core.dominio.Posicao;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.ferramentas.LivroDeOrdens.Ordem;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Módulo 8 — ferramentas que mudam o estado do mundo. {@code requiresConfirmation = true} marca no
 * {@code ToolMetadata} da ferramenta que ela só roda com a aprovação de uma pessoa: o {@code ToolCallingManager}
 * consulta a política ({@code ToolCallConfirmationPolicy.fromToolMetadata()} é a padrão) antes de executar qualquer
 * chamada da resposta do modelo.
 */
public class OrdensLab {

    private final LivroDeOrdens livro;

    public OrdensLab(LivroDeOrdens livro) {
        this.livro = livro;
    }

    @Tool(name = "emitirOrdem", requiresConfirmation = true, description = """
            Emite uma ordem de aplicação ou de resgate de cotas de um fundo para um cliente. Tem efeito real: \
            só use depois de o cliente pedir a operação com cliente, fundo, tipo e valor definidos.""")
    public Ordem emitirOrdem(
            @ToolParam(description = "Código do cliente, por exemplo C001") String codigoCliente,
            @ToolParam(description = "CNPJ do fundo ou o nome, inteiro ou em parte") String fundo,
            @ToolParam(description = "APLICACAO ou RESGATE") String tipo,
            @ToolParam(description = "Valor da ordem em reais, maior que zero") BigDecimal valor) {
        Cliente cliente = cliente(codigoCliente);
        Fundo alvo = fundo(fundo);
        String tipoNormalizado = tipo == null ? "" : tipo.strip().toUpperCase(Locale.ROOT);
        if (!tipoNormalizado.equals("APLICACAO") && !tipoNormalizado.equals("RESGATE")) {
            throw new IllegalArgumentException(Idioma.t("Tipo inválido: " + tipo + ". Use APLICACAO ou RESGATE.",
                    "Invalid type: " + tipo + ". Use APLICACAO or RESGATE."));
        }
        if (valor == null || valor.signum() <= 0) {
            throw new IllegalArgumentException(Idioma.t("O valor deve ser maior que zero.",
                    "The amount must be greater than zero."));
        }
        if (tipoNormalizado.equals("RESGATE")) {
            BigDecimal saldo = DadosSinteticos.posicoesDoCliente(cliente.codigo()).stream()
                    .filter(p -> p.cnpjFundo().equals(alvo.cnpj())).map(Posicao::quantidadeCotas)
                    .map(cotas -> cotas.multiply(alvo.valorCota())).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (saldo.compareTo(valor) < 0) {
                throw new IllegalArgumentException(Idioma.t(
                        "Saldo insuficiente: " + cliente.nome() + " tem R$ "
                        + saldo.setScale(2, java.math.RoundingMode.HALF_EVEN) + " em " + alvo.nome() + ".",
                        "Insufficient balance: " + cliente.nome() + " has R$ "
                        + saldo.setScale(2, java.math.RoundingMode.HALF_EVEN) + " in " + alvo.nome() + "."));
            }
        }
        return livro.registrar(cliente.codigo(), alvo.cnpj(), alvo.nome(), tipoNormalizado, valor);
    }

    @Tool(name = "cancelarOrdem", requiresConfirmation = true, description = """
            Cancela uma ordem que ainda está REGISTRADA, pelo número (ORD-0001, por exemplo).""")
    public Ordem cancelarOrdem(@ToolParam(description = "Número da ordem") String numero) {
        return livro.cancelar(numero);
    }

    @Tool(name = "consultarOrdem", description = "Consulta o status de uma ordem pelo número (ORD-0001, por exemplo).")
    public Ordem consultarOrdem(@ToolParam(description = "Número da ordem") String numero) {
        return livro.buscar(numero).orElseThrow(() -> new IllegalArgumentException(
                Idioma.t("Ordem não encontrada: " + numero, "Order not found: " + numero)));
    }

    private static Cliente cliente(String codigo) {
        String chave = codigo == null ? "" : codigo.strip().toUpperCase(Locale.ROOT);
        return DadosSinteticos.CLIENTES.stream().filter(c -> c.codigo().equals(chave)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(Idioma.t("Cliente não encontrado: " + codigo,
                        "Client not found: " + codigo)));
    }

    private static Fundo fundo(String texto) {
        String chave = texto == null ? "" : texto.strip().toLowerCase(Locale.ROOT);
        return DadosSinteticos.FUNDOS.stream()
                .filter(f -> f.cnpj().equals(texto == null ? "" : texto.strip()) || f.nome().toLowerCase(Locale.ROOT).contains(chave))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(Idioma.t("Fundo não encontrado: " + texto,
                        "Fund not found: " + texto)));
    }
}
