package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.observabilidade.ObservabilidadeService;
import com.gervasiodbjr.springailab.observabilidade.ObservabilidadeService.Pedido;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** Módulo 21: faz uma pergunta e mostra a árvore de spans; o painel mostra os traces de todo o app. */
@Controller
class ObservabilidadeController {

    private static final List<String> PERGUNTAS = List.of(
            "Qual é a cota atual do fundo Multimercado?",
            "Quanto o cliente C001 tem aplicado em cada fundo?",
            "Explique em uma frase o que é come-cotas.");

    private final ObservabilidadeService service;

    ObservabilidadeController(ObservabilidadeService service) {
        this.service = service;
    }

    @GetMapping("/modulos/observabilidade")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("observabilidade").orElseThrow());
        model.addAttribute("perguntas", PERGUNTAS);
        painel(model);
        return "modulos/observabilidade";
    }

    @PostMapping("/modulos/observabilidade/executar")
    String executar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                    @RequestParam(defaultValue = "") String pergunta,
                    @RequestParam(defaultValue = "false") boolean ferramentas,
                    @RequestParam(defaultValue = "false") boolean advisor, Model model) {
        try {
            model.addAttribute("execucao", service.executar(provedor, modelo, new Pedido(pergunta, ferramentas, advisor)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        painel(model);
        return "modulos/observabilidade :: resultado";
    }

    @GetMapping("/modulos/observabilidade/painel")
    String painelFragmento(Model model) {
        painel(model);
        return "modulos/observabilidade :: painel";
    }

    @PostMapping("/modulos/observabilidade/limpar")
    String limpar(Model model) {
        service.limpar();
        painel(model);
        return "modulos/observabilidade :: painel";
    }

    private void painel(Model model) {
        model.addAttribute("traces", service.traces());
        model.addAttribute("metricas", service.metricas());
    }
}
