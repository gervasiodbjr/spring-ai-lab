package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.mcp.McpClienteService;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Módulo 20: o Lab como servidor MCP. O servidor em si é a autoconfig do starter; a tela mostra o endpoint, como
 * ligar clientes de verdade e usa o cliente do módulo 19 (a conexão {@code lab-local}) para ver o servidor por dentro.
 */
@Controller
class McpServerController {

    static final String CONEXAO_LOCAL = "lab-local";

    private final McpClienteService cliente;
    private final Environment ambiente;

    McpServerController(McpClienteService cliente, Environment ambiente) {
        this.cliente = cliente;
        this.ambiente = ambiente;
    }

    @GetMapping("/modulos/mcp-server")
    String pagina(Model model) {
        String porta = ambiente.getProperty("local.server.port", ambiente.getProperty("server.port", "8090"));
        String endpoint = ambiente.getProperty("spring.ai.mcp.server.streamable-http.mcp-endpoint", "/mcp");
        model.addAttribute("modulo", ModuloLab.porSlug("mcp-server").orElseThrow());
        model.addAttribute("url", "http://localhost:" + porta + endpoint);
        model.addAttribute("nomeServidor", ambiente.getProperty("spring.ai.mcp.server.name", "mcp-server"));
        return "modulos/mcp-server";
    }

    @PostMapping("/modulos/mcp-server/inspecionar")
    String inspecionar(Model model) {
        try {
            model.addAttribute("inspecao", cliente.inspecionar(CONEXAO_LOCAL));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/mcp-client :: inspecao";
    }

    @PostMapping("/modulos/mcp-server/chamar")
    String chamar(@RequestParam String ferramenta, @RequestParam(defaultValue = "") String argumentos, Model model) {
        try {
            model.addAttribute("chamada", cliente.chamarFerramenta(CONEXAO_LOCAL, ferramenta, argumentos));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/mcp-client :: chamada";
    }

    @PostMapping("/modulos/mcp-server/recurso")
    String recurso(@RequestParam String uri, Model model) {
        try {
            model.addAttribute("recurso", cliente.lerRecurso(CONEXAO_LOCAL, uri));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/mcp-server :: recurso";
    }
}
