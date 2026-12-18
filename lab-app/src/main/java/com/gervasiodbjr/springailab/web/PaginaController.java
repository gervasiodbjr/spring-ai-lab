package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

/** Página inicial e telas dos módulos. Módulo ainda não implementado cai na tela "em construção". */
@Controller
class PaginaController {

    @GetMapping("/")
    String inicio() {
        return "inicio";
    }

    @GetMapping("/modulos/{slug}")
    String modulo(@PathVariable String slug, Model model) {
        ModuloLab modulo = ModuloLab.porSlug(slug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("modulo", modulo);
        return modulo.implementado() ? "modulos/" + slug : "modulos/em-construcao";
    }
}
