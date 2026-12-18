package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.ferramentas.BuscaFerramentasService;
import com.gervasiodbjr.springailab.ferramentas.BuscaFerramentasService.Execucao;
import com.gervasiodbjr.springailab.ferramentas.BuscaFerramentasService.Modo;
import com.gervasiodbjr.springailab.ferramentas.BuscaFerramentasService.Pedido;
import com.gervasiodbjr.springailab.ferramentas.BuscaFerramentasService.TipoIndice;
import com.gervasiodbjr.springailab.ferramentas.ExemplosBusca;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** Módulo 7: roda a pergunta com Tool Search, com todas as ferramentas, ou nos dois modos para comparar. */
@Controller
class BuscaFerramentasController {

    private final BuscaFerramentasService service;

    BuscaFerramentasController(BuscaFerramentasService service) {
        this.service = service;
    }

    @GetMapping("/modulos/tool-search")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("tool-search").orElseThrow());
        model.addAttribute("exemplos", ExemplosBusca.todos());
        model.addAttribute("catalogo", service.catalogo());
        model.addAttribute("indices", TipoIndice.values());
        return "modulos/tool-search";
    }

    @PostMapping("/modulos/tool-search/enviar")
    String enviar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                  @RequestParam(defaultValue = "") String pergunta,
                  @RequestParam(defaultValue = "BUSCA") String modo,
                  @RequestParam(defaultValue = "REGEX") String indice, Model model) {
        try {
            Pedido pedido = new Pedido(pergunta, "TODAS".equals(modo) ? Modo.TODAS : Modo.BUSCA,
                    "LUCENE".equals(indice) ? TipoIndice.LUCENE : TipoIndice.REGEX);
            List<Execucao> execucoes = "COMPARAR".equals(modo)
                    ? service.comparar(provedor, modelo, pedido)
                    : List.of(service.executar(provedor, modelo, pedido));
            model.addAttribute("execucoes", execucoes);
            model.addAttribute("comparacao", execucoes.size() > 1);
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/tool-search :: resultado";
    }
}
