package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.chat.ExemplosSaidaEstruturada;
import com.gervasiodbjr.springailab.chat.SaidaEstruturadaService;
import com.gervasiodbjr.springailab.chat.SaidaEstruturadaService.Alvo;
import com.gervasiodbjr.springailab.chat.SaidaEstruturadaService.Pedido;
import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

/**
 * Módulo 4: "Ver schema" mostra o JSON Schema e as instruções de formato do conversor (sem chamar o modelo);
 * "Extrair" chama o modelo com {@code .call().entity(...)} e mostra cada prompt enviado, a resposta bruta e o objeto.
 */
@Controller
class SaidaEstruturadaController {

    private final SaidaEstruturadaService service;

    SaidaEstruturadaController(SaidaEstruturadaService service) {
        this.service = service;
    }

    @GetMapping("/modulos/saida-estruturada")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("saida-estruturada").orElseThrow());
        model.addAttribute("exemplos", ExemplosSaidaEstruturada.todos());
        model.addAttribute("alvos", Alvo.values());
        return "modulos/saida-estruturada";
    }

    @PostMapping("/modulos/saida-estruturada/previa")
    String previa(@RequestParam Map<String, String> campos, Model model) {
        model.addAttribute("previa", service.previa(Alvo.de(campos.get("alvo"))));
        return "modulos/saida-estruturada :: resultado";
    }

    @PostMapping("/modulos/saida-estruturada/extrair")
    String extrair(@RequestParam Map<String, String> campos, Model model) {
        Pedido pedido = new Pedido(campos.get("instrucao"), campos.get("documento"), Alvo.de(campos.get("alvo")),
                "true".equals(campos.get("nativo")), "true".equals(campos.get("validar")));
        try {
            model.addAttribute("execucao", service.extrair(campos.get("provedor"),
                    campos.getOrDefault("modelo", ""), pedido));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/saida-estruturada :: resultado";
    }
}
