package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.chat.AdvisorsService;
import com.gervasiodbjr.springailab.chat.AdvisorsService.AdvisorDisponivel;
import com.gervasiodbjr.springailab.chat.AdvisorsService.Escolha;
import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Módulo 10: a tela liga e desliga os advisors do catálogo (campos {@code ligado.<id>} e {@code ordem.<id>}) e mostra
 * o que cada um fez com o request e a resposta.
 */
@Controller
class AdvisorsController {

    private final AdvisorsService service;

    AdvisorsController(AdvisorsService service) {
        this.service = service;
    }

    @GetMapping("/modulos/advisors")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("advisors").orElseThrow());
        model.addAttribute("advisors", AdvisorsService.catalogo());
        model.addAttribute("exemplos", AdvisorsService.exemplos());
        return "modulos/advisors";
    }

    @PostMapping("/modulos/advisors/enviar")
    String enviar(@RequestParam Map<String, String> campos, Model model) {
        List<Escolha> escolhas = new ArrayList<>();
        for (AdvisorDisponivel advisor : AdvisorsService.catalogo()) {
            if ("true".equals(campos.get("ligado." + advisor.id()))) {
                escolhas.add(new Escolha(advisor.id(), ordem(campos.get("ordem." + advisor.id()), advisor)));
            }
        }
        try {
            model.addAttribute("execucao", service.executar(campos.get("provedor"),
                    campos.getOrDefault("modelo", ""), campos.get("pergunta"), escolhas));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/advisors :: resultado";
    }

    private static int ordem(String texto, AdvisorDisponivel padrao) {
        try {
            return Integer.parseInt(texto.strip());
        } catch (RuntimeException e) {
            return padrao.ordemPadrao();
        }
    }
}
