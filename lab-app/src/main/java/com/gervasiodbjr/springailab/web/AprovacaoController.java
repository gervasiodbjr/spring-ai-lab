package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.Decisao;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.Pedido;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.Politica;
import com.gervasiodbjr.springailab.ferramentas.ExemplosAprovacao;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.HashMap;
import java.util.Map;

/**
 * Módulo 8: "Enviar" roda a conversa até o fim ou até a pausa; a pausa mostra as chamadas com Aprovar/Recusar, e
 * "Decidir" aplica as decisões e continua. As decisões chegam como {@code decisao.<chave>} e {@code motivo.<chave>}.
 */
@Controller
class AprovacaoController {

    private final AprovacaoService service;

    AprovacaoController(AprovacaoService service) {
        this.service = service;
    }

    @GetMapping("/modulos/confirmacao-tool")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("confirmacao-tool").orElseThrow());
        model.addAttribute("exemplos", ExemplosAprovacao.todos());
        model.addAttribute("ferramentas", service.ferramentas());
        model.addAttribute("politicas", Politica.values());
        model.addAttribute("ordens", service.ordens());
        return "modulos/confirmacao-tool";
    }

    @PostMapping("/modulos/confirmacao-tool/enviar")
    String enviar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                  @RequestParam(defaultValue = "") String pergunta,
                  @RequestParam(defaultValue = "METADATA") String politica, Model model) {
        try {
            model.addAttribute("resultado", service.iniciar(provedor, modelo,
                    new Pedido(pergunta, Politica.valueOf(politica))));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/confirmacao-tool :: resultado";
    }

    @PostMapping("/modulos/confirmacao-tool/decidir")
    String decidir(@RequestParam String id, @RequestParam Map<String, String> campos, Model model) {
        Map<String, Decisao> decisoes = new HashMap<>();
        campos.forEach((nome, valor) -> {
            if (nome.startsWith("decisao.")) {
                String chave = nome.substring("decisao.".length());
                decisoes.put(chave, new Decisao("APROVAR".equals(valor), campos.getOrDefault("motivo." + chave, "")));
            }
        });
        try {
            model.addAttribute("resultado", service.decidir(id, decisoes));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/confirmacao-tool :: resultado";
    }

    @GetMapping("/modulos/confirmacao-tool/ordens")
    String ordens(Model model) {
        model.addAttribute("ordens", service.ordens());
        return "modulos/confirmacao-tool :: ordens";
    }

    @PostMapping("/modulos/confirmacao-tool/ordens/limpar")
    String limpar(Model model) {
        service.limparOrdens();
        model.addAttribute("ordens", service.ordens());
        return "modulos/confirmacao-tool :: ordens";
    }
}
