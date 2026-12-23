package com.gervasiodbjr.springailab.cache;

import com.gervasiodbjr.springailab.core.i18n.Idioma;

import org.springframework.ai.chat.cache.semantic.SemanticCache;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.document.ContentFormatter;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@link SemanticCache} em memória: o mesmo contrato do {@code DefaultSemanticCache} do Redis, sem infraestrutura.
 * <p>
 * Cada pergunta vira um {@link Document} num {@link SimpleVectorStore} (o embedding da pergunta, mais o metadado
 * {@code escopo}); a resposta, que é um objeto {@link ChatResponse}, fica num mapa pelo id do documento. Um
 * {@code get} é uma {@code similaritySearch} de topK 1 com o limiar de similaridade e o filtro do escopo: sem acerto
 * acima do limiar, é falha de cache.
 * <p>
 * Os dados (store e respostas) são compartilhados entre as visões criadas por {@link #comLimiar}: trocar o limiar na
 * tela não esvazia o cache, só muda o quanto uma pergunta precisa se parecer com uma já respondida.
 */
public final class CacheEmMemoria implements SemanticCache {

    /** Uma pergunta guardada, para a tela listar. */
    public record Entrada(String pergunta, String escopo, Instant criadaEm, Instant expiraEm) {
    }

    /** O acerto de uma consulta: a resposta, a pergunta guardada que casou e a similaridade entre as duas. */
    public record Acerto(ChatResponse resposta, String perguntaGuardada, double score) {
    }

    private record Guardada(ChatResponse resposta, Entrada entrada) {
    }

    private static final class Dados {
        final SimpleVectorStore store;
        final Map<String, Guardada> respostas = new ConcurrentHashMap<>();

        Dados(EmbeddingModel embeddings) {
            this.store = SimpleVectorStore.builder(embeddings).build();
        }
    }

    /** O texto que vai ao modelo de embedding é só a pergunta, nunca os metadados. */
    private static final ContentFormatter SO_O_TEXTO = (documento, modo) -> documento.getText();

    private final Dados dados;
    private final double limiar;

    public CacheEmMemoria(EmbeddingModel embeddings, double limiar) {
        this(new Dados(embeddings), limiar);
    }

    private CacheEmMemoria(Dados dados, double limiar) {
        if (limiar < 0 || limiar > 1) {
            throw new IllegalArgumentException(Idioma.t("O limiar de similaridade deve ficar entre 0 e 1.", "The similarity threshold must be between 0 and 1."));
        }
        this.dados = dados;
        this.limiar = limiar;
    }

    /** A mesma memória, consultada com outro limiar. */
    public CacheEmMemoria comLimiar(double novoLimiar) {
        return new CacheEmMemoria(dados, novoLimiar);
    }

    public double limiar() {
        return limiar;
    }

    /** Como {@link #get(String, String)}, mas devolve também o score e a pergunta que casou. */
    public Optional<Acerto> buscar(String pergunta, String escopo) {
        List<Document> achados = dados.store.similaritySearch(SearchRequest.builder()
                .query(pergunta).topK(1).similarityThreshold(limiar)
                .filterExpression(new FilterExpressionBuilder().eq("escopo", normalizar(escopo)).build())
                .build());
        if (achados.isEmpty()) {
            return Optional.empty();
        }
        Document achado = achados.getFirst();
        Guardada guardada = dados.respostas.get(achado.getId());
        if (guardada == null) {
            return Optional.empty();
        }
        Instant expira = guardada.entrada().expiraEm();
        if (expira != null && Instant.now().isAfter(expira)) {
            remover(achado.getId());
            return Optional.empty();
        }
        return Optional.of(new Acerto(guardada.resposta(), guardada.entrada().pergunta(),
                achado.getScore() == null ? 0 : achado.getScore()));
    }

    /** As perguntas que estão no cache (sem as expiradas). */
    public List<Entrada> entradas() {
        Instant agora = Instant.now();
        List<Entrada> entradas = new ArrayList<>();
        dados.respostas.values().forEach(g -> {
            if (g.entrada().expiraEm() == null || agora.isBefore(g.entrada().expiraEm())) {
                entradas.add(g.entrada());
            }
        });
        entradas.sort(java.util.Comparator.comparing(Entrada::criadaEm));
        return entradas;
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
        String escopoFinal = normalizar(escopo);
        Instant agora = Instant.now();
        Entrada entrada = new Entrada(pergunta, escopoFinal, agora, ttl == null ? null : agora.plus(ttl));
        Document documento = new Document(pergunta, Map.of("escopo", escopoFinal));
        // O store embute o texto formatado com os metadados ("escopo: <hash>\n\n<pergunta>"). Sem esta exclusão o
        // hash do escopo entra no vetor da pergunta e derruba a similaridade com a pergunta pura que chega depois.
        documento.setContentFormatter(SO_O_TEXTO);
        dados.store.add(List.of(documento));
        dados.respostas.put(documento.getId(), new Guardada(resposta, entrada));
    }

    @Override
    public Optional<ChatResponse> get(String pergunta) {
        return get(pergunta, "");
    }

    @Override
    public Optional<ChatResponse> get(String pergunta, String escopo) {
        return buscar(pergunta, escopo).map(Acerto::resposta);
    }

    @Override
    public void clear() {
        List<String> ids = new ArrayList<>(dados.respostas.keySet());
        if (!ids.isEmpty()) {
            dados.store.delete(ids);
        }
        dados.respostas.clear();
    }

    @Override
    public VectorStore getStore() {
        return dados.store;
    }

    private void remover(String id) {
        dados.store.delete(List.of(id));
        dados.respostas.remove(id);
    }

    private static String normalizar(String escopo) {
        return escopo == null ? "" : escopo.strip();
    }
}
