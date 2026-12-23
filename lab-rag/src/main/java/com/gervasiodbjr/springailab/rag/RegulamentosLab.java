package com.gervasiodbjr.springailab.rag;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.ai.document.Document;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * O corpus do módulo 12: os regulamentos de três fundos fictícios da Lab DTVM, com quatro capítulos cada. Cada capítulo
 * vira um {@link Document} com metadados ({@code fundo}, {@code classe}, {@code risco}, {@code capitulo},
 * {@code titulo_capitulo}, {@code ano}) que o filtro de metadados da busca usa. As chaves são ASCII de propósito: o
 * parser do filtro as lê como identificadores.
 */
public final class RegulamentosLab {

    public static final String DI = "Lab Renda Fixa DI FIF";
    public static final String MACRO = "Lab Multimercado Macro FIF";
    public static final String ACOES = "Lab Ações Dividendos FIF";

    /** Um fundo do corpus. */
    public record Fundo(String nome, String classe, String risco, List<String> capitulos) {
    }

    private static final List<String> TITULOS = List.of("Do fundo", "Da política de investimento",
            "Das taxas", "Da movimentação e dos riscos");

    private static final List<Fundo> FUNDOS = List.of(
            new Fundo(DI, "Renda Fixa", "Baixo", List.of(
                    "O Lab Renda Fixa DI FIF é um fundo de investimento financeiro em cotas, constituído sob a forma de "
                    + "condomínio aberto, com prazo indeterminado. A Lab DTVM atua como administradora e gestora. O "
                    + "fundo busca acompanhar a variação do CDI.",
                    "No mínimo 95% do patrimônio líquido é aplicado em títulos públicos federais e em operações "
                    + "compromissadas lastreadas neles. É vedada a aplicação em crédito privado e em renda variável. "
                    + "A duração média da carteira não excede 90 dias.",
                    "A taxa de administração é de 0,30% ao ano sobre o patrimônio líquido, provisionada diariamente. "
                    + "Não há taxa de performance, taxa de ingresso nem taxa de saída.",
                    "As aplicações são convertidas em cotas no mesmo dia e os resgates são convertidos na data do "
                    + "pedido e pagos em D+0. O principal risco é o de variação das taxas de juros sobre os títulos "
                    + "da carteira; o risco de perda de capital é baixo.")),
            new Fundo(MACRO, "Multimercado", "Médio", List.of(
                    "O Lab Multimercado Macro FIF é um fundo de investimento financeiro em cotas, em condomínio "
                    + "aberto, destinado a investidores qualificados. A Lab DTVM é a administradora e a gestão é "
                    + "discricionária, com estratégia macroeconômica global.",
                    "O fundo pode aplicar em juros, câmbio, bolsa e commodities, no Brasil e no exterior, inclusive "
                    + "por meio de derivativos. Até 20% do patrimônio líquido pode ser aplicado em crédito privado. "
                    + "A alavancagem é permitida até duas vezes o patrimônio líquido.",
                    "A taxa de administração é de 1,50% ao ano. Há taxa de performance de 20% sobre o que exceder "
                    + "100% do CDI, cobrada semestralmente com linha d'água. Não há taxa de ingresso nem de saída.",
                    "As aplicações são convertidas em cotas no dia útil seguinte. Os resgates são convertidos em "
                    + "D+30 e pagos em D+31. Os riscos incluem a volatilidade dos mercados, a alavancagem e a "
                    + "possibilidade de perdas superiores ao capital investido.")),
            new Fundo(ACOES, "Ações", "Alto", List.of(
                    "O Lab Ações Dividendos FIF é um fundo de investimento financeiro em cotas, em condomínio "
                    + "aberto, destinado ao público em geral. A Lab DTVM atua como administradora. O fundo busca "
                    + "retorno de longo prazo em empresas com histórico de pagamento de dividendos.",
                    "No mínimo 67% do patrimônio líquido é aplicado em ações negociadas em bolsa, com foco em "
                    + "empresas que distribuem proventos de forma recorrente. O restante pode ficar em títulos "
                    + "públicos. É vedada a alavancagem.",
                    "A taxa de administração é de 2,00% ao ano. Não há taxa de performance. Há taxa de saída de "
                    + "1% sobre resgates feitos em menos de 90 dias da aplicação.",
                    "As aplicações são convertidas em cotas no dia útil seguinte. Os resgates são convertidos em "
                    + "D+1 e pagos em D+3. O fundo está sujeito à oscilação do preço das ações e pode ter perdas "
                    + "relevantes de capital; o risco é alto.")));

    private RegulamentosLab() {
    }

    public static List<Fundo> fundos() {
        return FUNDOS;
    }

    public static List<String> titulosCapitulos() {
        return TITULOS;
    }

    /** Um Document por capítulo de cada fundo, antes de cortar em chunks. */
    public static List<Document> documentos() {
        List<Document> documentos = new ArrayList<>();
        for (Fundo fundo : FUNDOS) {
            for (int i = 0; i < fundo.capitulos().size(); i++) {
                Map<String, Object> metadados = new LinkedHashMap<>();
                metadados.put("fundo", fundo.nome());
                metadados.put("classe", fundo.classe());
                metadados.put("risco", fundo.risco());
                metadados.put("capitulo", i + 1);
                metadados.put("titulo_capitulo", TITULOS.get(i));
                metadados.put("ano", 2026);
                documentos.add(new Document(fundo.nome() + " — " + TITULOS.get(i) + ". " + fundo.capitulos().get(i),
                        metadados));
            }
        }
        return documentos;
    }

    /** Perguntas de exemplo, uma por situação que a tela quer mostrar. */
    public static List<String> perguntas() {
        return List.of(
                Idioma.t("Em quanto tempo recebo o dinheiro de um resgate no fundo de ações?",
                        "How long does it take to receive the money from a redemption in the equity fund?"),
                Idioma.t("Qual fundo cobra taxa de performance e quanto?",
                        "Which fund charges a performance fee, and how much?"),
                Idioma.t("Posso aplicar em crédito privado no fundo DI?",
                        "Can I invest in private credit in the DI fund?"),
                Idioma.t("Quais são os riscos do fundo multimercado?",
                        "What are the risks of the multimarket fund?"));
    }

    public static List<String> filtros() {
        return List.of(
                "fundo == 'Lab Renda Fixa DI FIF'",
                "classe == 'Ações' || risco == 'Médio'",
                "capitulo >= 3 && classe != 'Renda Fixa'",
                "capitulo in [3, 4] && risco != 'Alto'");
    }
}
