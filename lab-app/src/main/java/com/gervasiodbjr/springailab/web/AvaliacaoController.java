package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.avaliacao.AvaliacaoService;
import com.gervasiodbjr.springailab.avaliacao.AvaliacaoService.Config;
import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.HashSet;
import java.util.List;

/** Módulo 22: bateria de perguntas sobre o RAG, avaliada pelos evaluators do Spring AI, e avaliação manual. */
@Controller
class AvaliacaoController {

    private final AvaliacaoService service;

    AvaliacaoController(AvaliacaoService service) {
        this.service = service;
    }

    @GetMapping("/modulos/avaliacao")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("avaliacao").orElseThrow());
        model.addAttribute("bateria", AvaliacaoService.bateria());
        model.addAttribute("fundos", AvaliacaoService.fundosDoCorpus());
        return "modulos/avaliacao";
    }

    @PostMapping("/modulos/avaliacao/bateria")
    String bateria(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                   @RequestParam String provedorEmb, @RequestParam(defaultValue = "") String modeloEmb,
                   @RequestParam String provedorJuiz, @RequestParam(defaultValue = "") String modeloJuiz,
                   @RequestParam(defaultValue = "3") int topK,
                   @RequestParam(defaultValue = "") List<String> casos, Model model) {
        try {
            model.addAttribute("relatorio", service.rodar(new Config(provedor, modelo, provedorEmb, modeloEmb,
                    provedorJuiz, modeloJuiz, topK, new HashSet<>(casos))));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/avaliacao :: bateria";
    }

    @PostMapping("/modulos/avaliacao/manual")
    String manual(@RequestParam String provedorJuiz, @RequestParam(defaultValue = "") String modeloJuiz,
                  @RequestParam(defaultValue = "") String pergunta, @RequestParam(defaultValue = "") String resposta,
                  @RequestParam(defaultValue = "") String contexto, Model model) {
        try {
            model.addAttribute("resultado", service.avaliar(provedorJuiz, modeloJuiz, pergunta, resposta, contexto));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/avaliacao :: manual";
    }
}
