package com.gervasiodbjr.springailab.cache;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CacheEmMemoriaTest {

    private final CacheEmMemoria cache = new CacheEmMemoria(new EmbeddingsDePalavras(), 0.8);

    private static ChatResponse resposta(String texto) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(texto))));
    }

    private static String texto(Optional<ChatResponse> resposta) {
        return resposta.orElseThrow().getResult().getOutput().getText();
    }

    @Test
    void perguntaParecidaDaAcertoComScoreEAPerguntaGuardada() {
        cache.set("taxa de administração do fundo multimercado", resposta("0,8% ao ano"), "clienteA");

        Optional<CacheEmMemoria.Acerto> acerto = cache.buscar("qual a taxa de administração do fundo multimercado", "clienteA");

        assertThat(acerto).isPresent();
        assertThat(acerto.get().perguntaGuardada()).isEqualTo("taxa de administração do fundo multimercado");
        assertThat(acerto.get().score()).isGreaterThan(0.8);
    }

    @Test
    void perguntaDiferenteEFalha() {
        cache.set("taxa de administração do fundo multimercado", resposta("0,8% ao ano"), "clienteA");

        assertThat(cache.get("prazo de resgate das cotas de ações", "clienteA")).isEmpty();
    }

    @Test
    void escopoIsolaAsRespostas() {
        cache.set("saldo da minha conta corrente", resposta("R$ 100"), "clienteA");

        assertThat(texto(cache.get("saldo da minha conta corrente", "clienteA"))).isEqualTo("R$ 100");
        assertThat(cache.get("saldo da minha conta corrente", "clienteB")).isEmpty();
        assertThat(cache.get("saldo da minha conta corrente")).isEmpty();
    }

    @Test
    void limiarMaisAltoRecusaOQueUmMaisBaixoAceita() {
        cache.set("taxa de administração do fundo multimercado", resposta("0,8%"), "x");
        String parecida = "taxa do fundo multimercado";

        assertThat(cache.comLimiar(0.5).get(parecida, "x")).isPresent();
        assertThat(cache.comLimiar(0.99).get(parecida, "x")).isEmpty();
    }

    @Test
    void ttlExpiraAEntrada() throws InterruptedException {
        cache.set("prazo de resgate das cotas", resposta("D+1"), "x", Duration.ofMillis(50));
        assertThat(cache.get("prazo de resgate das cotas", "x")).isPresent();

        Thread.sleep(80);

        assertThat(cache.get("prazo de resgate das cotas", "x")).isEmpty();
        assertThat(cache.entradas()).isEmpty();
    }

    @Test
    void clearEsvaziaTudoEAsVisoesCompartilhamOsDados() {
        CacheEmMemoria outra = cache.comLimiar(0.5);
        cache.set("prazo de resgate das cotas", resposta("D+1"), "x");
        assertThat(outra.entradas()).hasSize(1);

        outra.clear();

        assertThat(cache.get("prazo de resgate das cotas", "x")).isEmpty();
        assertThat(cache.entradas()).isEmpty();
    }

    @Test
    void limiarForaDeFaixaEhRecusado() {
        assertThatThrownBy(() -> cache.comLimiar(1.5)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void decoradorAnotaConsultasEGravacoes() {
        CacheObservado observado = new CacheObservado(cache);

        assertThat(observado.get("prazo de resgate das cotas", "x")).isEmpty();
        observado.set("prazo de resgate das cotas", resposta("D+1"), "x", null);
        assertThat(observado.get("prazo do resgate das cotas", "x")).isPresent();

        assertThat(observado.eventos()).extracting(CacheObservado.Evento::tipo, CacheObservado.Evento::acerto)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(CacheObservado.Evento.Tipo.CONSULTA, false),
                        org.assertj.core.groups.Tuple.tuple(CacheObservado.Evento.Tipo.GRAVACAO, false),
                        org.assertj.core.groups.Tuple.tuple(CacheObservado.Evento.Tipo.CONSULTA, true));
        assertThat(observado.eventos().getLast().score()).isNotNull();
    }
}
