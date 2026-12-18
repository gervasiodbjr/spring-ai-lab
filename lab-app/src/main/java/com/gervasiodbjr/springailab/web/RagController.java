package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.rag.RagService;
import com.gervasiodbjr.springailab.rag.RagService.Consulta;
import com.gervasiodbjr.springailab.rag.RegulamentosLab;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Módulo 12: indexa o corpus de regulamentos num vector store em memória (um por modelo de embedding), busca trechos
 * com filtro de metadados e responde com o advisor de RAG. Cada rota devolve um fragmento da página.
 */
@Controller
class RagController {

    private final RagService service;

    RagController(RagService service) {
        this.service = service;
    }

    @GetMapping("/modulos/rag")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("rag").orElseThrow());
        model.addAttribute("fundos", RegulamentosLab.fundos());
        model.addAttribute("titulosCapitulos", RegulamentosLab.titulosCapitulos());
        model.addAttribute("perguntas", RegulamentosLab.perguntas());
        model.addAttribute("filtros", RegulamentosLab.filtros());
        return "modulos/rag";
    }

    @PostMapping("/modulos/rag/indexar")
    String indexar(@RequestParam String provedorEmb, @RequestParam(defaultValue = "") String modeloEmb, Model model) {
        try {
            model.addAttribute("indexacao", service.indexar(provedorEmb, modeloEmb));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/rag :: indexacao";
    }

    @PostMapping("/modulos/rag/buscar")
    String buscar(@RequestParam String provedorEmb, @RequestParam(defaultValue = "") String modeloEmb,
                  @RequestParam(defaultValue = "") String pergunta, @RequestParam(defaultValue = "4") int topK,
                  @RequestParam(defaultValue = "0") double limiar, @RequestParam(defaultValue = "") String filtro,
                  Model model) {
        try {
            model.addAttribute("busca", service.buscar(provedorEmb, modeloEmb,
                    new Consulta(pergunta, topK, limiar, filtro)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/rag :: resultado";
    }

    @PostMapping("/modulos/rag/perguntar")
    String perguntar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                     @RequestParam String provedorEmb, @RequestParam(defaultValue = "") String modeloEmb,
                     @RequestParam(defaultValue = "") String pergunta, @RequestParam(defaultValue = "4") int topK,
                     @RequestParam(defaultValue = "0") double limiar, @RequestParam(defaultValue = "") String filtro,
                     @RequestParam(defaultValue = "false") boolean reescrever,
                     @RequestParam(defaultValue = "false") boolean comparar, Model model) {
        try {
            model.addAttribute("resposta", service.perguntar(provedor, modelo, provedorEmb, modeloEmb,
                    new Consulta(pergunta, topK, limiar, filtro), reescrever, comparar));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/rag :: resultado";
    }
}
