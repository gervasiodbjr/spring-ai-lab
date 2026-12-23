package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.mcp.McpClienteService;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Set;

/** Módulo 19: conecta a servidores MCP, lista o que eles oferecem e deixa o modelo usar as tools. */
@Controller
class McpClientController {

    private final McpClienteService service;

    McpClientController(McpClienteService service) {
        this.service = service;
    }

    @GetMapping("/modulos/mcp-client")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("mcp-client").orElseThrow());
        model.addAttribute("conexoes", service.conexoes());
        return "modulos/mcp-client";
    }

    @PostMapping("/modulos/mcp-client/inspecionar")
    String inspecionar(@RequestParam String conexao, Model model) {
        try {
            model.addAttribute("inspecao", service.inspecionar(conexao));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/mcp-client :: inspecao";
    }

    @PostMapping("/modulos/mcp-client/chamar")
    String chamar(@RequestParam String conexao, @RequestParam String ferramenta,
                  @RequestParam(defaultValue = "") String argumentos, Model model) {
        try {
            model.addAttribute("chamada", service.chamarFerramenta(conexao, ferramenta, argumentos));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/mcp-client :: chamada";
    }

    @PostMapping("/modulos/mcp-client/conversar")
    String conversar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                     @RequestParam String conexao, @RequestParam(defaultValue = "") String pergunta,
                     @RequestParam(name = "ferramentas", required = false) List<String> ferramentas, Model model) {
        try {
            model.addAttribute("conversa", service.conversar(provedor, modelo, conexao, pergunta,
                    ferramentas == null ? Set.of() : Set.copyOf(ferramentas)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/mcp-client :: conversa";
    }

    @PostMapping("/modulos/mcp-client/desconectar")
    String desconectar(@RequestParam String conexao, Model model) {
        try {
            service.desconectar(conexao);
            model.addAttribute("aviso", Idioma.t("Conexão " + conexao + " encerrada.", "Connection " + conexao + " closed."));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/mcp-client :: inspecao";
    }
}
