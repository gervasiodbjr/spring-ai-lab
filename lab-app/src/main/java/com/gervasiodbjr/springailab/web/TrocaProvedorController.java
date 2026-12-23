package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.chat.TrocaProvedorService;
import com.gervasiodbjr.springailab.chat.TrocaProvedorService.OpcoesPortaveis;
import com.gervasiodbjr.springailab.provedores.ProvedorInfo;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.ArrayList;
import java.util.List;

/**
 * Módulo 2: cada coluna da tela faz o seu POST, em paralelo, e recebe o fragmento com a resposta.
 * Assim a latência de cada provedor aparece de forma independente.
 */
@Controller
class TrocaProvedorController {

    private final TrocaProvedorService service;
    private final ProvedoresIA provedores;

    TrocaProvedorController(TrocaProvedorService service, ProvedoresIA provedores) {
        this.service = service;
        this.provedores = provedores;
    }

    @PostMapping("/modulos/troca-provedor/call")
    String call(@RequestParam String provedor,
                @RequestParam(defaultValue = "") String modelo,
                @RequestParam(defaultValue = "") String system,
                @RequestParam String mensagem,
                @RequestParam(required = false) Double temperatura,
                @RequestParam(required = false) Integer maxTokens,
                Model model) {
        model.addAttribute("avisos", avisos(provedor, temperatura));
        try {
            model.addAttribute("resposta",
                    service.perguntar(provedor, modelo, system, mensagem, new OpcoesPortaveis(temperatura, maxTokens)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/troca-provedor :: resultado";
    }

    /** O que a Portable Model API não consegue garantir para este provedor. */
    private List<String> avisos(String provedor, Double temperatura) {
        List<String> avisos = new ArrayList<>();
        ProvedorInfo info = provedores.provedor(provedor).orElse(null);
        if (info != null && temperatura != null && !info.aceitaTemperatura()) {
            avisos.add(info.tipo() == TipoProvedor.ANTHROPIC
                    ? Idioma.t("temperatura não enviada: a API da Anthropic não aceita mais esse parâmetro",
                            "temperature not sent: the Anthropic API no longer accepts this parameter")
                    : Idioma.t("temperatura não enviada: " + info.nome() + " está com aceita-temperatura: false no yaml",
                            "temperature not sent: " + info.nome() + " has aceita-temperatura: false in the yaml")
                      + Idioma.t(" (modelos de raciocínio só aceitam o valor padrão)", " (reasoning models only accept the default value)"));
        }
        return avisos;
    }
}
