package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.chat.ChatBasicoService;
import com.gervasiodbjr.springailab.chat.RespostaChat;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import reactor.core.publisher.Flux;

/** Módulo 1: endpoints da tela de chat básico. */
@Controller
class ChatBasicoController {

    private final ChatBasicoService service;

    ChatBasicoController(ChatBasicoService service) {
        this.service = service;
    }

    /** .call(): chamado pelo HTMX, devolve o fragmento com a resposta e as métricas. */
    @PostMapping("/modulos/chat-basico/call")
    String call(@RequestParam(defaultValue = "") String provedor, @RequestParam(defaultValue = "") String modelo,
                @RequestParam String mensagem, Model model) {
        try {
            RespostaChat resposta = service.perguntar(provedor, modelo, mensagem);
            model.addAttribute("resposta", resposta);
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/chat-basico :: resultado-call";
    }

    /**
     * .stream(): Server-Sent Events. Cada pedaço vai como JSON ({"t": "..."}) para preservar
     * espaços e quebras de linha, que o formato SSE cortaria se fossem enviados crus.
     */
    @GetMapping(path = "/modulos/chat-basico/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @ResponseBody
    Flux<ServerSentEvent<Pedaco>> stream(@RequestParam(defaultValue = "") String provedor,
                                         @RequestParam(defaultValue = "") String modelo,
                                         @RequestParam String mensagem) {
        return Flux.defer(() -> service.perguntarEmStreaming(provedor, modelo, mensagem))
                .map(texto -> ServerSentEvent.builder(new Pedaco(texto)).event("token").build())
                .concatWith(Flux.just(ServerSentEvent.builder(new Pedaco("")).event("fim").build()))
                .onErrorResume(e -> Flux.just(
                        ServerSentEvent.builder(new Pedaco(Erros.descrever(e))).event("erro").build()));
    }

    record Pedaco(String t) {
    }
}
