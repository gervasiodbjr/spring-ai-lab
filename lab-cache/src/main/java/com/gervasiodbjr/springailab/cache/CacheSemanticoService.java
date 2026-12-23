package com.gervasiodbjr.springailab.cache;

import com.gervasiodbjr.springailab.chat.GravadorChatModel;
import com.gervasiodbjr.springailab.chat.RespostaChat;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.ai.chat.cache.semantic.SemanticCache;
import org.springframework.ai.chat.cache.semantic.SemanticCacheAdvisor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.redis.cache.semantic.DefaultSemanticCache;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import redis.clients.jedis.RedisClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Módulo 13 — Semantic Caching.
 * <p>
 * O {@link SemanticCacheAdvisor} do Spring AI fica na frente do modelo: antes de chamar, procura no cache uma pergunta
 * parecida (mesmo escopo, similaridade acima do limiar); se achar, devolve a resposta guardada e o modelo nem é
 * chamado; senão, deixa a chamada seguir e guarda a resposta. O advisor funciona com qualquer {@link SemanticCache};
 * o Lab oferece dois:
 * <ul>
 *     <li>{@link Backend#MEMORIA}: {@link CacheEmMemoria}, sem infraestrutura, some quando o app reinicia;</li>
 *     <li>{@link Backend#REDIS}: o {@code DefaultSemanticCache} oficial, sobre o Redis com busca vetorial. Só liga
 *     com {@code lab.cache.redis.habilitado=true} e um Redis Stack no ar (veja o {@code compose.yaml}).</li>
 * </ul>
 * O embedding das perguntas usa o modelo escolhido na tela: um cache por modelo, porque vetores de modelos diferentes
 * não se comparam.
 */
@Service
public class CacheSemanticoService {

    static final int MAX_TOKENS = 512;
    static final String ATRIBUTO_ESCOPO = "escopo";

    public enum Backend {
        MEMORIA, REDIS;

        public String rotulo() {
            return switch (this) {
                case MEMORIA -> Idioma.t("Em memória", "In memory");
                case REDIS -> "Redis (DefaultSemanticCache)";
            };
        }
    }

    /**
     * O que a pergunta recebe. {@code escopo} em branco faz o advisor ignorar o cache; {@code ttlSegundos} 0 não
     * expira.
     */
    public record Pedido(Backend backend, String provedorChat, String modeloChat, String provedorEmb,
                         String modeloEmb, String pergunta, String escopo, double limiar, long ttlSegundos) {

        public Pedido {
            if (pergunta == null || pergunta.isBlank()) {
                throw new IllegalArgumentException(Idioma.t("Escreva uma pergunta.", "Write a question."));
            }
            if (limiar < 0 || limiar > 1) {
                throw new IllegalArgumentException(Idioma.t("O limiar de similaridade deve ficar entre 0 e 1.", "The similarity threshold must be between 0 and 1."));
            }
            if (ttlSegundos < 0) {
                throw new IllegalArgumentException(Idioma.t("O TTL não pode ser negativo.", "The TTL cannot be negative."));
            }
            backend = backend == null ? Backend.MEMORIA : backend;
            escopo = escopo == null ? "" : escopo.strip();
        }
    }

    /** Totais de um cache desde que o app subiu (ou desde a última limpeza). */
    public record Totais(long perguntas, long acertos, long chamadasEvitadas, long tokensEconomizados) {

        public long falhas() {
            return perguntas - acertos;
        }

        public String taxaDeAcerto() {
            return perguntas == 0 ? "—" : Math.round(100.0 * acertos / perguntas) + "%";
        }
    }

    /**
     * O resultado de uma pergunta.
     *
     * @param acerto            a resposta veio do cache
     * @param chamadasAoModelo  quantas vezes o ChatModel foi chamado (0 no acerto)
     * @param tokensEconomizados tokens da chamada que o acerto evitou (o uso registrado na resposta guardada)
     * @param ignorouOCache     o escopo veio em branco: o advisor não leu nem gravou
     * @param modeloEmbedding   o modelo que embute as perguntas
     */
    public record Resultado(Backend backend, RespostaChat resposta, boolean acerto, int chamadasAoModelo,
                            int tokensEconomizados, boolean ignorouOCache, List<CacheObservado.Evento> eventos,
                            String modeloEmbedding, Totais totais) {
    }

    private static final class Contadores {
        final AtomicLong perguntas = new AtomicLong();
        final AtomicLong acertos = new AtomicLong();
        final AtomicLong tokens = new AtomicLong();

        Totais totais() {
            return new Totais(perguntas.get(), acertos.get(), acertos.get(), tokens.get());
        }
    }

    private final ProvedoresIA provedores;
    private final boolean redisHabilitado;
    private final String redisHost;
    private final int redisPorta;

    private final Map<String, CacheEmMemoria> memorias = new ConcurrentHashMap<>();
    private final Map<String, SemanticCache> redis = new ConcurrentHashMap<>();
    private final Map<String, Contadores> contadores = new ConcurrentHashMap<>();
    private volatile RedisClient clienteRedis;

    public CacheSemanticoService(ProvedoresIA provedores,
                                 @Value("${lab.cache.redis.habilitado:false}") boolean redisHabilitado,
                                 @Value("${lab.cache.redis.host:localhost}") String redisHost,
                                 @Value("${lab.cache.redis.porta:6379}") int redisPorta) {
        this.provedores = provedores;
        this.redisHabilitado = redisHabilitado;
        this.redisHost = redisHost;
        this.redisPorta = redisPorta;
    }

    /** Os provedores que montam o chat e os embeddings (para quem quiser outro serviço sobre os mesmos). */
    ProvedoresIA provedores() {
        return provedores;
    }

    public boolean redisHabilitado() {
        return redisHabilitado;
    }

    public String redisEndereco() {
        return redisHost + ":" + redisPorta;
    }

    /** Pergunta ao modelo passando pelo advisor de cache. */
    public Resultado perguntar(Pedido pedido) {
        SemanticCache cache = cache(pedido.backend(), pedido.provedorEmb(), pedido.modeloEmb(), pedido.limiar());
        CacheObservado observado = new CacheObservado(cache);
        GravadorChatModel gravador = new GravadorChatModel(provedores.chatModel(pedido.provedorChat(), pedido.modeloChat()));

        SemanticCacheAdvisor.Builder advisor = SemanticCacheAdvisor.builder()
                .cache(observado)
                .scopeResolver(requisicao -> (String) requisicao.context().get(ATRIBUTO_ESCOPO));
        if (pedido.ttlSegundos() > 0) {
            advisor.ttl(Duration.ofSeconds(pedido.ttlSegundos()));
        }

        long inicio = System.nanoTime();
        ChatResponse chat = ChatClient.builder(gravador).build().prompt()
                .options(provedores.opcoes(pedido.provedorChat(), null, MAX_TOKENS))
                .system(Idioma.t("Você é o assistente da Lab DTVM. Responda em português, em até 3 frases.",
                        "You are the assistant of Lab DTVM. Answer in English, in up to 3 sentences."))
                .user(pedido.pergunta())
                .advisors(advisor.build())
                .advisors(a -> a.param(ATRIBUTO_ESCOPO, pedido.escopo()))
                .call().chatResponse();
        long ms = (System.nanoTime() - inicio) / 1_000_000;

        int chamadas = gravador.chamadas().size();
        boolean ignorou = pedido.escopo().isBlank();
        boolean acerto = !ignorou && chamadas == 0;
        RespostaChat resposta = RespostaChat.de(chat, ms);
        int economizados = acerto && resposta.tokensTotal() != null ? resposta.tokensTotal() : 0;

        Contadores total = contadores.computeIfAbsent(chaveContadores(pedido.backend(), pedido.provedorEmb(),
                pedido.modeloEmb()), k -> new Contadores());
        total.perguntas.incrementAndGet();
        if (acerto) {
            total.acertos.incrementAndGet();
            total.tokens.addAndGet(economizados);
        }
        return new Resultado(pedido.backend(), resposta, acerto, chamadas, economizados, ignorou,
                observado.eventos(), provedores.modeloEmbeddingEfetivo(pedido.provedorEmb(), pedido.modeloEmb()),
                total.totais());
    }

    /** As perguntas guardadas no cache em memória do modelo de embedding (o Redis não as lista aqui). */
    public List<CacheEmMemoria.Entrada> entradas(String provedorEmb, String modeloEmb) {
        CacheEmMemoria memoria = memorias.get(chaveMemoria(provedorEmb, modeloEmb));
        return memoria == null ? List.of() : memoria.entradas();
    }

    public Totais totais(Backend backend, String provedorEmb, String modeloEmb) {
        Contadores total = contadores.get(chaveContadores(backend, provedorEmb, modeloEmb));
        return total == null ? new Totais(0, 0, 0, 0) : total.totais();
    }

    /** Esvazia o cache do modelo de embedding e zera os totais. */
    public void limpar(Backend backend, String provedorEmb, String modeloEmb) {
        cache(backend, provedorEmb, modeloEmb, 0.9).clear();
        contadores.remove(chaveContadores(backend, provedorEmb, modeloEmb));
    }

    /** Responde se há um Redis atendendo no endereço configurado. */
    public String statusRedis() {
        if (!redisHabilitado) {
            return Idioma.t("desligado: defina lab.cache.redis.habilitado=true", "disabled: set lab.cache.redis.habilitado=true");
        }
        try {
            clienteRedis().ping();
            return null;
        } catch (RuntimeException e) {
            return Idioma.t("sem resposta em " + redisEndereco() + " (suba o Redis Stack: docker compose up -d redis)",
                    "no response from " + redisEndereco() + " (start Redis Stack: docker compose up -d redis)");
        }
    }

    private SemanticCache cache(Backend backend, String provedorEmb, String modeloEmb, double limiar) {
        if (backend == Backend.MEMORIA) {
            return memorias.computeIfAbsent(chaveMemoria(provedorEmb, modeloEmb),
                    k -> new CacheEmMemoria(provedores.embeddingModel(provedorEmb, modeloEmb), limiar)).comLimiar(limiar);
        }
        String problema = statusRedis();
        if (problema != null) {
            throw new IllegalStateException(Idioma.t("O Redis não está disponível: " + problema + ".",
                    "Redis is not available: " + problema + "."));
        }
        String modelo = provedores.modeloEmbeddingEfetivo(provedorEmb, modeloEmb);
        String nome = provedorEmb + "-" + modelo.replaceAll("[^A-Za-z0-9]+", "-");
        // mesmo índice e prefixo para todos os limiares: só a instância muda, os dados no Redis são os mesmos
        return redis.computeIfAbsent(nome + "|" + limiar, k -> {
            EmbeddingModel embeddings = new EmbeddingSoDoTexto(provedores.embeddingModel(provedorEmb, modeloEmb));
            return DefaultSemanticCache.builder()
                    .jedisClient(clienteRedis())
                    .embeddingModel(embeddings)
                    .similarityThreshold(limiar)
                    .indexName("lab-cache-" + nome)
                    .prefix("lab-cache:" + nome + ":")
                    .build();
        });
    }

    private RedisClient clienteRedis() {
        RedisClient cliente = clienteRedis;
        if (cliente == null) {
            synchronized (this) {
                if (clienteRedis == null) {
                    clienteRedis = RedisClient.builder().hostAndPort(redisHost, redisPorta).build();
                }
                cliente = clienteRedis;
            }
        }
        return cliente;
    }

    private String chaveMemoria(String provedorEmb, String modeloEmb) {
        return provedorEmb + "|" + provedores.modeloEmbeddingEfetivo(provedorEmb, modeloEmb);
    }

    private String chaveContadores(Backend backend, String provedorEmb, String modeloEmb) {
        return backend + "|" + chaveMemoria(provedorEmb, modeloEmb);
    }
}
