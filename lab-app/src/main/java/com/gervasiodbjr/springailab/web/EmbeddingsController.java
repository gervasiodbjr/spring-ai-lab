package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.embeddings.EmbeddingsService;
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
    private static final Map<String, String> EXEMPLOS = new LinkedHashMap<>();

    static {
        EXEMPLOS.put("Mesmo sentido, outras palavras", """
                Quanto custa administrar o fundo por ano?
                Qual a taxa de administração cobrada do cotista?
                Em quantos dias o dinheiro do resgate cai na conta?
                Qual o prazo de liquidação do resgate?
                O fundo investe em títulos públicos federais.
                A carteira é composta por papéis do Tesouro Nacional.""");
        EXEMPLOS.put("Mesmas palavras, sentidos diferentes", """
                O banco aprovou o crédito do cliente.
                O cliente sentou no banco da praça.
                A ação da empresa subiu 5% hoje.
                A ação judicial foi arquivada ontem.
                O juiz julgou o processo.
                O processo de resgate leva um dia.""");
        EXEMPLOS.put("Português, inglês e ruído", """
                O fundo tem baixo risco.
                The fund has low risk.
                O fundo tem alto risco.
                Receita de bolo de cenoura com cobertura de chocolate.
                Como assar um bolo de cenoura fofinho.""");
    }

    private final EmbeddingsService service;

    EmbeddingsController(EmbeddingsService service) {
        this.service = service;
    }

    @GetMapping("/modulos/embeddings")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("embeddings").orElseThrow());
        model.addAttribute("exemplos", EXEMPLOS);
        model.addAttribute("frasesIniciais", EXEMPLOS.values().iterator().next());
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
