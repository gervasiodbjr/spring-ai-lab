package com.gervasiodbjr.springailab.ferramentas;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Módulo 7 — o catálogo grande de ferramentas da Lab DTVM: as 3 reais do módulo 6 (cotação, fundos e posição de
 * cliente) mais {@value #QUANTIDADE_FICTICIAS} fictícias, em 8 categorias. As fictícias existem para pesar no prompt:
 * têm nome, descrição e schema como as reais, mas devolvem um texto sintético fixo.
 */
public final class CatalogoFerramentas {

    private static final Set<String> REAIS = Set.of("listarFundos", "consultarCotacao", "posicaoCliente");

    private static final List<Fictica> FICTICIAS = List.of(
            f("Fundos", "consultarTaxaAdministracao", "Consulta a taxa de administração anual de um fundo da Lab DTVM."),
            f("Fundos", "consultarTaxaPerformance", "Consulta a taxa de performance e o benchmark de um fundo."),
            f("Fundos", "consultarRegulamento", "Devolve o resumo do regulamento de um fundo: público-alvo, política de investimento e prazos."),
            f("Fundos", "consultarCarteiraFundo", "Lista os ativos da carteira de um fundo na última competência."),
            f("Fundos", "consultarRentabilidadeFundo", "Consulta a rentabilidade acumulada de um fundo no mês, no ano e em 12 meses."),
            f("Fundos", "consultarPrazoResgate", "Informa o prazo de conversão e de pagamento do resgate de um fundo."),
            f("Fundos", "consultarLaminaFundo", "Devolve a lâmina de informações essenciais de um fundo."),
            f("Fundos", "consultarPatrimonioMedio", "Consulta o patrimônio líquido médio de um fundo nos últimos 12 meses."),
            f("Clientes", "consultarCadastroCliente", "Devolve os dados cadastrais de um cliente: nome, documento, e-mail e telefone."),
            f("Clientes", "consultarPerfilInvestidor", "Devolve o perfil de investidor (suitability) de um cliente e a data da última atualização."),
            f("Clientes", "consultarExtratoCliente", "Lista as movimentações de um cliente no mês: aplicações, resgates e come-cotas."),
            f("Clientes", "consultarContaBancaria", "Devolve a conta bancária cadastrada de um cliente para crédito de resgates."),
            f("Clientes", "atualizarEmailCliente", "Atualiza o e-mail de contato de um cliente."),
            f("Clientes", "consultarProcuradores", "Lista os procuradores e representantes legais de um cliente."),
            f("Operações", "consultarStatusOrdem", "Consulta o status de uma ordem de aplicação ou resgate pelo número da ordem."),
            f("Operações", "listarOrdensPendentes", "Lista as ordens de aplicação e resgate pendentes de liquidação de um cliente."),
            f("Operações", "consultarCalendarioLiquidacao", "Informa as datas de cotização e liquidação de uma operação."),
            f("Operações", "consultarLimiteAplicacao", "Consulta o limite de aplicação disponível de um cliente em um fundo."),
            f("Operações", "simularResgate", "Simula o valor líquido de um resgate, com impostos e taxas."),
            f("Operações", "consultarHorarioCorte", "Informa o horário de corte para ordens de um fundo."),
            f("Tributário", "calcularImpostoRenda", "Calcula o imposto de renda sobre o rendimento de um resgate pela tabela regressiva."),
            f("Tributário", "calcularComeCotas", "Calcula o come-cotas semestral de um cliente em um fundo de renda fixa ou multimercado."),
            f("Tributário", "calcularIOF", "Calcula o IOF de um resgate feito antes de 30 dias."),
            f("Tributário", "emitirInformeRendimentos", "Emite o informe de rendimentos anual de um cliente para a declaração de imposto de renda."),
            f("Tributário", "consultarAliquotaFundo", "Informa a alíquota e o regime tributário aplicável a um fundo."),
            f("Tributário", "consultarCustoMedio", "Calcula o custo médio de aquisição das cotas de um cliente em um fundo."),
            f("Regulatório", "consultarLimiteConcentracao", "Verifica os limites de concentração por emissor de um fundo segundo a CVM 175."),
            f("Regulatório", "consultarEnquadramentoFundo", "Informa se um fundo está enquadrado nos limites do regulamento e da CVM 175."),
            f("Regulatório", "consultarPrazoEnvioCVM", "Consulta o prazo de envio de um informe obrigatório à CVM."),
            f("Regulatório", "consultarFatoRelevante", "Lista os fatos relevantes publicados por um fundo."),
            f("Regulatório", "consultarAssembleias", "Lista as assembleias de cotistas convocadas para um fundo."),
            f("Regulatório", "consultarCheckPLD", "Consulta o resultado da verificação de prevenção à lavagem de dinheiro de um cliente."),
            f("Relatórios", "gerarExtratoMensal", "Gera o extrato mensal de um cliente em PDF."),
            f("Relatórios", "gerarRelatorioRentabilidade", "Gera o relatório de rentabilidade da carteira de um cliente no período."),
            f("Relatórios", "gerarRelatorioGestao", "Gera o relatório mensal de gestão de um fundo."),
            f("Relatórios", "exportarPosicoesCSV", "Exporta as posições de todos os cotistas de um fundo em CSV."),
            f("Relatórios", "consultarRankingFundos", "Devolve o ranking de rentabilidade dos fundos da Lab DTVM."),
            f("Relatórios", "consultarComparativoBenchmark", "Compara a rentabilidade de um fundo com o CDI e o Ibovespa."),
            f("Mercado", "consultarTaxaSelic", "Consulta a taxa Selic vigente."),
            f("Mercado", "consultarTaxaCDI", "Consulta a taxa CDI do dia."),
            f("Mercado", "consultarIndiceInflacao", "Consulta o IPCA do último mês e acumulado em 12 meses."),
            f("Mercado", "consultarCotacaoDolar", "Consulta a cotação do dólar comercial."),
            f("Mercado", "consultarCurvaJuros", "Consulta os vértices da curva de juros prefixada."),
            f("Mercado", "consultarIbovespa", "Consulta o fechamento do índice Ibovespa."),
            f("Atendimento", "abrirChamado", "Abre um chamado de atendimento para um cliente."),
            f("Atendimento", "consultarChamado", "Consulta o andamento de um chamado de atendimento pelo número."),
            f("Atendimento", "agendarContato", "Agenda um contato do gerente de relacionamento com um cliente."),
            f("Atendimento", "consultarAgenciaMaisProxima", "Informa o ponto de atendimento mais próximo de um CEP."));

    /** Quantas das ferramentas são fictícias. */
    public static final int QUANTIDADE_FICTICIAS = 48;

    private CatalogoFerramentas() {
    }

    /** Todas as ferramentas, reais e fictícias, prontas para registrar. */
    public static List<ToolCallback> todas() {
        List<ToolCallback> todas = new ArrayList<>();
        for (ToolCallback real : ToolCallbacks.from(new FerramentasLab())) {
            if (REAIS.contains(real.getToolDefinition().name())) {
                todas.add(real);
            }
        }
        for (Fictica ficticia : FICTICIAS) {
            todas.add(FunctionToolCallback
                    .builder(ficticia.nome(), (Entrada entrada) -> new Resposta(ficticia.nome(), entrada.chave(),
                            "Dado sintético da ferramenta " + ficticia.nome() + " para " + entrada.chave() + "."))
                    .description(ficticia.descricao())
                    .inputType(Entrada.class)
                    .build());
        }
        return todas;
    }

    /** Nome → categoria; as 3 reais ficam em "Fundos" e "Clientes". */
    public static String categoria(String nome) {
        return switch (nome) {
            case "listarFundos", "consultarCotacao" -> "Fundos";
            case "posicaoCliente" -> "Clientes";
            default -> FICTICIAS.stream().filter(f -> f.nome().equals(nome)).map(Fictica::categoria).findFirst()
                    .orElse("—");
        };
    }

    public static boolean real(String nome) {
        return REAIS.contains(nome);
    }

    private static Fictica f(String categoria, String nome, String descricao) {
        return new Fictica(categoria, nome, descricao);
    }

    private record Fictica(String categoria, String nome, String descricao) {
    }

    /** Entrada comum das fictícias. */
    public record Entrada(
            @JsonPropertyDescription("Identificador do alvo da consulta: código do cliente, CNPJ do fundo, número da ordem...")
            String chave) {
    }

    public record Resposta(String ferramenta, String chave, String resultado) {
    }
}
