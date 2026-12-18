package com.gervasiodbjr.springailab.cache;

import org.springframework.ai.chat.cache.semantic.SemanticCache;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.vectorstore.VectorStore;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.ArrayList;
import java.util.Optional;

/**
 * Decorador de {@link SemanticCache} que anota cada consulta e cada gravação que o {@code SemanticCacheAdvisor} faz.
 * É assim que a tela sabe se a pergunta foi acerto ou falha, sem mexer no advisor. Um por requisição: acumula estado.
 * <p>
 * Com o cache em memória, a anotação traz também o score e a pergunta guardada que casou. O
 * {@code SemanticCache} do Redis só devolve a resposta, então esses dois ficam nulos.
 */
public final class CacheObservado implements SemanticCache {

    /**
     * Um evento do cache.
     *
     * @param tipo             CONSULTA ou GRAVACAO
     * @param acerto           na consulta, se houve resposta guardada; na gravação, sempre falso
     * @param score            similaridade com a pergunta guardada (só no cache em memória; senão nulo)
     * @param perguntaGuardada a pergunta que casou (só no cache em memória; senão nula)
     */
    public record Evento(Tipo tipo, String pergunta, String escopo, boolean acerto, Double score,
                         String perguntaGuardada, long ms) {

        public enum Tipo { CONSULTA, GRAVACAO }
    }

    private final SemanticCache delegado;
    private final List<Evento> eventos = Collections.synchronizedList(new ArrayList<>());

    public CacheObservado(SemanticCache delegado) {
        this.delegado = delegado;
    }

    public List<Evento> eventos() {
        return List.copyOf(eventos);
    }

    @Override
    public Optional<ChatResponse> get(String pergunta) {
        return get(pergunta, "");
    }

    @Override
    public Optional<ChatResponse> get(String pergunta, String escopo) {
        long inicio = System.nanoTime();
        Optional<ChatResponse> resposta;
        Double score = null;
        String guardada = null;
        if (delegado instanceof CacheEmMemoria memoria) {
            Optional<CacheEmMemoria.Acerto> acerto = memoria.buscar(pergunta, escopo);
            resposta = acerto.map(CacheEmMemoria.Acerto::resposta);
            score = acerto.map(CacheEmMemoria.Acerto::score).orElse(null);
            guardada = acerto.map(CacheEmMemoria.Acerto::perguntaGuardada).orElse(null);
        } else {
            resposta = delegado.get(pergunta, escopo);
        }
        eventos.add(new Evento(Evento.Tipo.CONSULTA, pergunta, escopo, resposta.isPresent(), score, guardada,
                (System.nanoTime() - inicio) / 1_000_000));
        return resposta;
    }

    @Override
    public void set(String pergunta, ChatResponse resposta) {
        set(pergunta, resposta, "", null);
    }

    @Override
    public void set(String pergunta, ChatResponse resposta, String escopo) {
        set(pergunta, resposta, escopo, null);
    }

    @Override
    public void set(String pergunta, ChatResponse resposta, Duration ttl) {
        set(pergunta, resposta, "", ttl);
    }

    @Override
    public void set(String pergunta, ChatResponse resposta, String escopo, Duration ttl) {
        long inicio = System.nanoTime();
        delegado.set(pergunta, resposta, escopo, ttl);
        eventos.add(new Evento(Evento.Tipo.GRAVACAO, pergunta, escopo, false, null, null,
                (System.nanoTime() - inicio) / 1_000_000));
    }

    @Override
    public void clear() {
        delegado.clear();
    }

    @Override
    public VectorStore getStore() {
        return delegado.getStore();
    }
}
