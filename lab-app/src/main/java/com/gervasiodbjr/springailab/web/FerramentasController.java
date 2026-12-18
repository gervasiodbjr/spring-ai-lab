package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.core.dominio.DadosSinteticos;
import com.gervasiodbjr.springailab.ferramentas.ExemplosFerramentas;
import com.gervasiodbjr.springailab.ferramentas.FerramentasService;
import com.gervasiodbjr.springailab.ferramentas.FerramentasService.Pedido;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.HashSet;
import java.util.List;

/** Módulo 6: pergunta + ferramentas marcadas; devolve a timeline das chamadas e a resposta do modelo. */
@Controller
class FerramentasController {

    private final FerramentasService service;

    FerramentasController(FerramentasService service) {
        this.service = service;
    }

    @GetMapping("/modulos/ferramentas")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("ferramentas").orElseThrow());
        model.addAttribute("exemplos", ExemplosFerramentas.todos());
        model.addAttribute("ferramentas", service.catalogo());
        model.addAttribute("clientes", DadosSinteticos.CLIENTES);
        return "modulos/ferramentas";
    }

    @PostMapping("/modulos/ferramentas/enviar")
    String enviar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                  @RequestParam(defaultValue = "") String pergunta,
                  @RequestParam(name = "ferramenta", required = false) List<String> ferramentas,
                  @RequestParam(defaultValue = "") String cliente, Model model) {
        try {
            model.addAttribute("execucao", service.executar(provedor, modelo,
                    new Pedido(pergunta, new HashSet<>(ferramentas == null ? List.of() : ferramentas), cliente)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/ferramentas :: resultado";
    }
}
