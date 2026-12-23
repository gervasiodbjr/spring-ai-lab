package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.chat.ExemplosPrompt;
import com.gervasiodbjr.springailab.chat.PromptsService;
import com.gervasiodbjr.springailab.chat.PromptsService.Delimitador;
import com.gervasiodbjr.springailab.chat.PromptsService.Pedido;
import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Módulo 3: "Renderizar" monta as mensagens com PromptTemplate (sem chamar o modelo);
 * "Enviar" renderiza e chama o modelo pelo ChatClient. As variáveis chegam como campos {@code var.<nome>}.
 */
@Controller
class PromptsController {

    private static final String PREFIXO = "var.";

    private final PromptsService service;

    PromptsController(PromptsService service) {
        this.service = service;
    }

    @GetMapping("/modulos/prompts")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("prompts").orElseThrow());
        model.addAttribute("exemplos", ExemplosPrompt.todos());
        model.addAttribute("delimitadores", Delimitador.values());
        return "modulos/prompts";
    }

    @PostMapping("/modulos/prompts/renderizar")
    String renderizar(@RequestParam Map<String, String> campos, Model model) {
        try {
            model.addAttribute("renderizacao", service.renderizar(pedido(campos)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Idioma.t("Template inválido — ", "Invalid template — ") + erroDeTemplate(e));
        }
        return "modulos/prompts :: resultado";
    }

    @PostMapping("/modulos/prompts/enviar")
    String enviar(@RequestParam Map<String, String> campos, Model model) {
        Pedido pedido = pedido(campos);
        try {
            model.addAttribute("renderizacao", service.renderizar(pedido));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Idioma.t("Template inválido, nada foi enviado — ", "Invalid template, nothing was sent — ")
                    + erroDeTemplate(e));
            return "modulos/prompts :: resultado";
        }
        try {
            PromptsService.Execucao execucao = service.executar(
                    campos.get("provedor"), campos.getOrDefault("modelo", ""), pedido);
            model.addAttribute("resposta", execucao.resposta());
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/prompts :: resultado";
    }

    /**
     * O StringTemplate só manda o detalhe do erro de sintaxe para o log (a exceção chega sem mensagem).
     * O caso mais comum aqui são chaves de JSON lidas como variáveis.
     */
    private static String erroDeTemplate(RuntimeException e) {
        String mensagem = Erros.descrever(e);
        if (mensagem.startsWith("STException")) {
            return Idioma.t("o StringTemplate não conseguiu ler o template (o detalhe vai para o log do app). "
                   + "Se ele tem chaves de JSON, troque o delimitador para < >.",
                   "StringTemplate could not read the template (the details go to the app log). "
                   + "If it has JSON braces, switch the delimiter to < >.");
        }
        return mensagem;
    }

    /** Campo de variável vazio não entra no mapa: assim o ValidationMode.THROW acusa a falta. */
    private static Pedido pedido(Map<String, String> campos) {
        Map<String, Object> variaveis = new LinkedHashMap<>();
        campos.forEach((nome, valor) -> {
            if (nome.startsWith(PREFIXO) && valor != null && !valor.isBlank()) {
                variaveis.put(nome.substring(PREFIXO.length()), valor);
            }
        });
        Delimitador delimitador = "ANGULARES".equals(campos.get("delimitador"))
                ? Delimitador.ANGULARES : Delimitador.CHAVES;
        return new Pedido(campos.get("system"), campos.get("user"), variaveis, delimitador,
                "true".equals(campos.get("tudoNoUser")));
    }
}
