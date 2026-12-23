package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.embeddings.EmbeddingsService;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.LinkedHashMap;
import java.util.Map;

/** Módulo 14: embute frases e mostra a matriz de similaridade do cosseno como heatmap. */
@Controller
class EmbeddingsController {

    /** Conjuntos de frases prontos: sinônimos sem palavras em comum, palavras em comum com sentidos diferentes. */
    private static Map<String, String> exemplos() {
        Map<String, String> exemplos = new LinkedHashMap<>();
        exemplos.put(Idioma.t("Mesmo sentido, outras palavras", "Same meaning, other words"), Idioma.t("""
                Quanto custa administrar o fundo por ano?
                Qual a taxa de administração cobrada do cotista?
                Em quantos dias o dinheiro do resgate cai na conta?
                Qual o prazo de liquidação do resgate?
                O fundo investe em títulos públicos federais.
                A carteira é composta por papéis do Tesouro Nacional.""", """
                How much does it cost to manage the fund per year?
                What is the administration fee charged to the unitholder?
                In how many days does the redemption money reach the account?
                What is the settlement period for a redemption?
                The fund invests in federal government bonds.
                The portfolio is made up of National Treasury securities."""));
        exemplos.put(Idioma.t("Mesmas palavras, sentidos diferentes", "Same words, different meanings"), Idioma.t("""
                O banco aprovou o crédito do cliente.
                O cliente sentou no banco da praça.
                A ação da empresa subiu 5% hoje.
                A ação judicial foi arquivada ontem.
                O juiz julgou o processo.
                O processo de resgate leva um dia.""", """
                The bank approved the client's loan.
                The client sat on the park bench.
                The company's share rose 5% today.
                The lawsuit was dismissed yesterday.
                The judge ruled on the case.
                The redemption process takes one day."""));
        exemplos.put(Idioma.t("Português, inglês e ruído", "Portuguese, English and noise"), Idioma.t("""
                O fundo tem baixo risco.
                The fund has low risk.
                O fundo tem alto risco.
                Receita de bolo de cenoura com cobertura de chocolate.
                Como assar um bolo de cenoura fofinho.""", """
                The fund has low risk.
                O fundo tem baixo risco.
                The fund has high risk.
                Carrot cake recipe with chocolate frosting.
                How to bake a fluffy carrot cake."""));
        return exemplos;
    }

    private final EmbeddingsService service;

    EmbeddingsController(EmbeddingsService service) {
        this.service = service;
    }

    @GetMapping("/modulos/embeddings")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("embeddings").orElseThrow());
        Map<String, String> exemplos = exemplos();
        model.addAttribute("exemplos", exemplos);
        model.addAttribute("frasesIniciais", exemplos.values().iterator().next());
        return "modulos/embeddings";
    }

    @PostMapping("/modulos/embeddings/analisar")
    String analisar(@RequestParam String provedorEmb, @RequestParam(defaultValue = "") String modeloEmb,
                    @RequestParam(defaultValue = "") String frases, Model model) {
        try {
            model.addAttribute("analise", service.analisar(provedorEmb, modeloEmb, EmbeddingsService.separar(frases)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/embeddings :: resultado";
    }
}
