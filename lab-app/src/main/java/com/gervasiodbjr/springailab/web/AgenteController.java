package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.agente.AgenteService;
import com.gervasiodbjr.springailab.agente.AgenteService.Pedido;
import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.Decisao;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Módulo 23: o agente da administradora (Session + RAG + MCP + tool com confirmação). As decisões da pausa chegam
 * como {@code decisao.<chave>} e {@code motivo.<chave>}, como no módulo 8.
 */
@Controller
class AgenteController {

    private static final List<String> EXEMPLOS = List.of(
            "Qual a taxa de administração e o prazo de resgate do Lab Multimercado Macro?",
            "Quanto o cliente C001 tem em cada fundo?",
            "Aplique R$ 10.000 do cliente C001 no Lab Renda Fixa DI FIF.",
            "Qual é a cota atual desse fundo?",
            "Resgate R$ 5.000 do Lab Ações Dividendos para o C002.");

    private final AgenteService service;

    AgenteController(AgenteService service) {
        this.service = service;
    }

    @GetMapping("/modulos/agente-final")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("agente-final").orElseThrow());
        model.addAttribute("exemplos", EXEMPLOS);
        model.addAttribute("ordens", service.ordens());
        return "modulos/agente-final";
    }

    @PostMapping("/modulos/agente-final/enviar")
    String enviar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                  @RequestParam(defaultValue = "") String sessaoId, @RequestParam(defaultValue = "") String mensagem,
                  @RequestParam(defaultValue = "") String provedorEmb, @RequestParam(defaultValue = "") String modeloEmb,
                  @RequestParam(defaultValue = "false") boolean usarRag,
                  @RequestParam(defaultValue = "false") boolean usarMcp, Model model) {
        try {
            model.addAttribute("resultado", service.enviar(provedor, modelo, new Pedido(sessaoId, mensagem,
                    usarRag ? provedorEmb : "", modeloEmb, usarMcp)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/agente-final :: resultado";
    }

    @PostMapping("/modulos/agente-final/decidir")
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
        return "modulos/agente-final :: resultado";
    }

    @GetMapping("/modulos/agente-final/ordens")
    String ordens(Model model) {
        model.addAttribute("ordens", service.ordens());
        return "modulos/agente-final :: ordens";
    }

    @PostMapping("/modulos/agente-final/ordens/limpar")
    String limpar(Model model) {
        service.limparOrdens();
        model.addAttribute("ordens", service.ordens());
        return "modulos/agente-final :: ordens";
    }
}
