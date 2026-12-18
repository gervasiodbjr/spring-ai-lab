package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.chat.ExemplosMultimodal;
import com.gervasiodbjr.springailab.chat.ImagensSinteticas;
import com.gervasiodbjr.springailab.chat.MultimodalService;
import com.gervasiodbjr.springailab.chat.MultimodalService.Anexo;
import com.gervasiodbjr.springailab.chat.MultimodalService.Modo;
import com.gervasiodbjr.springailab.chat.MultimodalService.Pedido;
import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Módulo 5: a tela envia (multipart) a pergunta, os ids das imagens de exemplo marcadas e os arquivos escolhidos.
 * As imagens de exemplo são servidas por {@code /modulos/multimodal/amostras/{id}.png}.
 */
@Controller
class MultimodalController {

    private final MultimodalService service;

    MultimodalController(MultimodalService service) {
        this.service = service;
    }

    @GetMapping("/modulos/multimodal")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("multimodal").orElseThrow());
        model.addAttribute("exemplos", ExemplosMultimodal.todos());
        model.addAttribute("amostras", ImagensSinteticas.amostras());
        model.addAttribute("modos", Modo.values());
        return "modulos/multimodal";
    }

    @GetMapping("/modulos/multimodal/amostras/{id}.png")
    ResponseEntity<byte[]> amostra(@PathVariable String id) {
        ImagensSinteticas.amostra(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1))).body(ImagensSinteticas.png(id));
    }

    @PostMapping("/modulos/multimodal/perguntar")
    String perguntar(@RequestParam(required = false) String provedor,
                     @RequestParam(required = false) String modelo,
                     @RequestParam(required = false) String pergunta,
                     @RequestParam(required = false) String modo,
                     @RequestParam(name = "amostra", required = false) List<String> amostras,
                     @RequestParam(name = "arquivos", required = false) List<MultipartFile> arquivos,
                     Model model) {
        try {
            List<Anexo> anexos = new ArrayList<>();
            if (amostras != null) {
                for (String id : amostras) {
                    ImagensSinteticas.amostra(id).ifPresent(a ->
                            anexos.add(Anexo.de(a.arquivo(), ImagensSinteticas.png(a.id()))));
                }
            }
            if (arquivos != null) {
                for (MultipartFile arquivo : arquivos) {
                    if (!arquivo.isEmpty()) anexos.add(Anexo.de(arquivo.getOriginalFilename(), bytes(arquivo)));
                }
            }
            model.addAttribute("execucao", service.perguntar(provedor, modelo == null ? "" : modelo,
                    new Pedido(pergunta, anexos, Modo.de(modo))));
        } catch (RuntimeException e) {
            model.addAttribute("erro", e instanceof IllegalArgumentException ? e.getMessage() : Erros.descrever(e));
        }
        return "modulos/multimodal :: resultado";
    }

    private static byte[] bytes(MultipartFile arquivo) {
        try {
            return arquivo.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
