package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.midia.ExemplosImagemAudio;
import com.gervasiodbjr.springailab.midia.ImagemAudioService;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.Audio;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.FormatoAudio;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.FormatoTranscricao;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.PedidoFala;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.PedidoImagem;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.PedidoTranscricao;
import com.gervasiodbjr.springailab.provedores.CapacidadeMidia;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.ai.openai.OpenAiAudioSpeechOptions;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Módulo 15: três formulários na mesma tela (imagem, fala e transcrição), cada um com o seu POST, que devolve um
 * fragmento. A imagem e o áudio gerados voltam embutidos no HTML como data URL.
 */
@Controller
class ImagemAudioController {

    private final ImagemAudioService service;
    private final ProvedoresIA provedores;

    ImagemAudioController(ImagemAudioService service, ProvedoresIA provedores) {
        this.service = service;
        this.provedores = provedores;
    }

    /**
     * Um provedor no seletor de uma capacidade de mídia.
     *
     * @param modelos os modelos daquela capacidade, separados por vírgula (data-modelos do seletor-modelo.js)
     * @param tipo    OPENAI ou GEMINI (data-tipo): a tela troca as vozes e os avisos conforme o tipo
     */
    record OpcaoProvedor(String id, String nome, boolean disponivel, String indisponivelPorque, String modelos,
                         String tipo) {
    }

    @GetMapping("/modulos/imagem-audio")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("imagem-audio").orElseThrow());
        model.addAttribute("exemplosImagem", ExemplosImagemAudio.imagens());
        model.addAttribute("exemplosFala", ExemplosImagemAudio.falas());
        model.addAttribute("contextoTranscricao", ExemplosImagemAudio.CONTEXTO_TRANSCRICAO);
        model.addAttribute("vozes", Arrays.stream(OpenAiAudioSpeechOptions.Voice.values())
                .map(OpenAiAudioSpeechOptions.Voice::getValue).toList());
        model.addAttribute("vozesGemini", ImagemAudioService.VOZES_GEMINI);
        model.addAttribute("formatosAudio", FormatoAudio.values());
        model.addAttribute("formatosTranscricao", FormatoTranscricao.values());
        for (CapacidadeMidia capacidade : CapacidadeMidia.values()) {
            List<OpcaoProvedor> opcoes = opcoes(capacidade);
            String sufixo = switch (capacidade) {
                case IMAGEM -> "Imagem";
                case FALA -> "Fala";
                case TRANSCRICAO -> "Transcricao";
            };
            model.addAttribute("opcoes" + sufixo, opcoes);
            model.addAttribute("padrao" + sufixo, primeiroDisponivel(opcoes));
        }
        model.addAttribute("semImagemPorque", motivoSemModelos(CapacidadeMidia.IMAGEM));
        model.addAttribute("semFalaPorque", motivoSemModelos(CapacidadeMidia.FALA));
        model.addAttribute("semTranscricaoPorque", motivoSemModelos(CapacidadeMidia.TRANSCRICAO));
        return "modulos/imagem-audio";
    }

    @PostMapping("/modulos/imagem-audio/imagem")
    String imagem(@RequestParam(required = false) String provedor,
                  @RequestParam(required = false) String modelo,
                  @RequestParam(required = false) String prompt,
                  @RequestParam(required = false) String tamanho,
                  @RequestParam(required = false) String qualidade,
                  @RequestParam(required = false) Integer quantidade,
                  Model model) {
        try {
            model.addAttribute("imagem", service.gerarImagem(provedor, modelo,
                    PedidoImagem.de(prompt, tamanho, qualidade, quantidade)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", mensagem(e));
        }
        return "modulos/imagem-audio :: resultado-imagem";
    }

    @PostMapping("/modulos/imagem-audio/fala")
    String fala(@RequestParam(required = false) String provedor,
                @RequestParam(required = false) String modelo,
                @RequestParam(required = false) String texto,
                @RequestParam(required = false) String voz,
                @RequestParam(required = false) String formato,
                @RequestParam(required = false) Double velocidade,
                @RequestParam(required = false) String instrucoes,
                @RequestParam(defaultValue = "false") boolean streaming,
                Model model) {
        try {
            model.addAttribute("fala", service.falar(provedor, modelo, new PedidoFala(texto, voz,
                    FormatoAudio.de(formato), velocidade == null ? 1.0 : velocidade, instrucoes, streaming)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", mensagem(e));
        }
        return "modulos/imagem-audio :: resultado-fala";
    }

    @PostMapping("/modulos/imagem-audio/transcrever")
    String transcrever(@RequestParam(required = false) String provedor,
                       @RequestParam(required = false) String modelo,
                       @RequestParam(required = false) MultipartFile audio,
                       @RequestParam(required = false) String idioma,
                       @RequestParam(required = false) String contexto,
                       @RequestParam(required = false) String formato,
                       @RequestParam(required = false) Double temperatura,
                       Model model) {
        try {
            Audio arquivo = audio == null || audio.isEmpty() ? null : Audio.de(audio.getOriginalFilename(), bytes(audio));
            model.addAttribute("transcricao", service.transcrever(provedor, modelo, new PedidoTranscricao(arquivo,
                    idioma, contexto, FormatoTranscricao.de(formato), temperatura)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", mensagem(e));
        }
        return "modulos/imagem-audio :: resultado-transcricao";
    }

    /** Os provedores com modelos de mídia no Spring AI (tipos openai e gemini) e com essa capacidade no yaml. */
    private List<OpcaoProvedor> opcoes(CapacidadeMidia capacidade) {
        return provedores.provedores().stream()
                .filter(p -> p.tipo().temMidia() && p.oferece(capacidade))
                .map(p -> new OpcaoProvedor(p.id(), p.nome(), p.disponivel(), p.indisponivelPorque(),
                        String.join(",", p.modelosDe(capacidade)), p.tipo().name()))
                .toList();
    }

    /** null quando há ao menos um provedor disponível para a capacidade. */
    private String motivoSemModelos(CapacidadeMidia capacidade) {
        List<OpcaoProvedor> opcoes = opcoes(capacidade);
        if (opcoes.stream().anyMatch(OpcaoProvedor::disponivel)) {
            return null;
        }
        if (opcoes.isEmpty()) {
            return Idioma.t("Nenhum provedor do tipo openai ou gemini tem lab.ai.provedores.<id>.midia.",
                    "No provider of type openai or gemini has lab.ai.provedores.<id>.midia.")
                   + capacidade.chaveYaml() + Idioma.t(" no application.yaml.", " in application.yaml.");
        }
        return Idioma.t("Nenhum provedor com " + capacidade.interfaceSpringAi() + " está disponível: ",
                "No provider with " + capacidade.interfaceSpringAi() + " is available: ")
               + opcoes.stream().map(o -> o.nome() + " (" + o.indisponivelPorque() + ")").toList()
               + Idioma.t(". Exporte OPENAI_API_KEY ou GEMINI_API_KEY e reinicie o app.",
               ". Export OPENAI_API_KEY or GEMINI_API_KEY and restart the app.");
    }

    private static String mensagem(RuntimeException e) {
        if (e instanceof IllegalArgumentException) {
            return e.getMessage();
        }
        String descricao = Erros.descrever(e);
        if (descricao.toLowerCase(Locale.ROOT).contains("must be verified")) {
            descricao += Idioma.t(" — a OpenAI exige verificar a organização antes de liberar os modelos gpt-image.",
                    " — OpenAI requires verifying the organization before unlocking the gpt-image models.");
        }
        return descricao;
    }

    private static byte[] bytes(MultipartFile arquivo) {
        try {
            return arquivo.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String primeiroDisponivel(List<OpcaoProvedor> opcoes) {
        return opcoes.stream().filter(OpcaoProvedor::disponivel).map(OpcaoProvedor::id).findFirst().orElse(null);
    }
}
