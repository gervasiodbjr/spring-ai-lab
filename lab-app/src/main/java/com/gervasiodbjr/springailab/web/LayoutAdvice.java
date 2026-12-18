package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.Fase;
import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.provedores.ProvedorInfo;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Coloca no model de todas as telas o menu lateral e a lista de provedores configurados. */
@ControllerAdvice
class LayoutAdvice {

    private final ProvedoresIA provedores;

    LayoutAdvice(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    @ModelAttribute("menu")
    Map<Fase, List<ModuloLab>> menu() {
        Map<Fase, List<ModuloLab>> menu = new LinkedHashMap<>();
        for (Fase fase : Fase.values()) {
            menu.put(fase, ModuloLab.daFase(fase));
        }
        return menu;
    }

    @ModelAttribute("provedores")
    List<ProvedorInfo> provedores() {
        return provedores.provedores();
    }

    @ModelAttribute("provedorPadrao")
    String provedorPadrao() {
        return provedores.padrao();
    }
}
