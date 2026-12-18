package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.sessoes.ConversasService;
import com.gervasiodbjr.springailab.sessoes.ConversasService.Compactacao;
import com.gervasiodbjr.springailab.sessoes.ConversasService.Pedido;
import com.gervasiodbjr.springailab.sessoes.ExemplosConversas;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Módulo 9: lista de sessões, envio de uma pergunta numa sessão (a nova ou uma existente), o log de eventos, a
 * compaction manual e a busca no log. Cada rota devolve um fragmento que a página troca no lugar.
 */
@Controller
class SessoesController {

    private final ConversasService service;

    SessoesController(ConversasService service) {
        this.service = service;
    }

    @GetMapping("/modulos/sessoes")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("sessoes").orElseThrow());
        model.addAttribute("exemplos", ExemplosConversas.todos());
        model.addAttribute("sessoes", service.listar());
        return "modulos/sessoes";
    }

    @GetMapping("/modulos/sessoes/lista")
    String lista(Model model) {
        model.addAttribute("sessoes", service.listar());
        return "modulos/sessoes :: sessoes";
    }

    @PostMapping("/modulos/sessoes/enviar")
    String enviar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                  @RequestParam(defaultValue = "") String sessao, @RequestParam(defaultValue = "") String pergunta,
                  @RequestParam(defaultValue = "NENHUMA") String compactacao,
                  @RequestParam(defaultValue = "20") int gatilho, @RequestParam(defaultValue = "10") int manter,
                  @RequestParam(defaultValue = "false") boolean recall, Model model) {
        try {
            model.addAttribute("envio", service.enviar(provedor, modelo,
                    new Pedido(sessao, pergunta, Compactacao.valueOf(compactacao), gatilho, manter, recall)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
            model.addAttribute("sessaoAtual", sessao);
        }
        return "modulos/sessoes :: resultado";
    }

    @PostMapping("/modulos/sessoes/compactar")
    String compactar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                     @RequestParam String sessao, @RequestParam String compactacao,
                     @RequestParam(defaultValue = "1") int manter, Model model) {
        try {
            model.addAttribute("compactado", service.compactar(provedor, modelo, sessao, Compactacao.valueOf(compactacao), manter));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/sessoes :: compactacao";
    }

    @GetMapping("/modulos/sessoes/log")
    String log(@RequestParam String id, Model model) {
        model.addAttribute("resumo", service.resumo(id));
        model.addAttribute("eventos", service.eventos(id));
        return "modulos/sessoes :: log";
    }

    @GetMapping("/modulos/sessoes/buscar")
    String buscar(@RequestParam String id, @RequestParam(defaultValue = "") String termos,
                  @RequestParam(defaultValue = "false") boolean todos, Model model) {
        model.addAttribute("achados", service.buscar(id, termos, todos));
        return "modulos/sessoes :: achados";
    }

    @PostMapping("/modulos/sessoes/excluir")
    String excluir(@RequestParam String id, Model model) {
        service.excluir(id);
        model.addAttribute("sessoes", service.listar());
        return "modulos/sessoes :: sessoes";
    }
}
