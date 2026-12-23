package com.gervasiodbjr.springailab.rag;

import com.gervasiodbjr.springailab.chat.GravadorChatModel;
import com.gervasiodbjr.springailab.chat.RespostaChat;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionTextParser;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Módulo 12 — RAG modular e Vector Store.
 * <p>
 * Três caminhos sobre o mesmo corpus ({@link RegulamentosLab}):
 * <ul>
 *     <li>{@link #indexar}: corta os regulamentos em chunks e os grava num {@link SimpleVectorStore} (em memória). O
 *     store embute cada chunk com o {@code EmbeddingModel} escolhido: um store por modelo de embedding, porque os
 *     vetores de modelos diferentes não se comparam;</li>
 *     <li>{@link #buscar}: só a recuperação, {@code similaritySearch} com topK, limiar de similaridade e filtro de
 *     metadados em texto (a sintaxe parecida com SQL). Mostra o score de cada trecho;</li>
 *     <li>{@link #perguntar}: o {@link RetrievalAugmentationAdvisor} faz a recuperação e injeta os trechos no prompt;
 *     o {@link GravadorChatModel} mostra o prompt que de fato chegou ao modelo.</li>
 * </ul>
 */
@Service
public class RagService {

    static final int MAX_TOKENS = 1024;
    static final int TOKENS_POR_CHUNK = 120;

    private final ProvedoresIA provedores;
    private final Map<String, Indice> indices = new ConcurrentHashMap<>();
    private final FilterExpressionTextParser parser = new FilterExpressionTextParser();

    public RagService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    /** Um store e o que se sabe dele. */
    private record Indice(SimpleVectorStore store, int chunks, int dimensoes, long indexacaoMs) {
    }

    /** O que a busca recebe. {@code filtro} vazio não filtra; {@code limiar} 0 aceita tudo. */
    public record Consulta(String pergunta, int topK, double limiar, String filtro) {

        public Consulta {
            if (pergunta == null || pergunta.isBlank()) {
                throw new IllegalArgumentException(Idioma.t("Escreva uma pergunta.", "Write a question."));
            }
            if (topK < 1 || topK > 20) {
                throw new IllegalArgumentException(Idioma.t("O topK deve ficar entre 1 e 20.", "topK must be between 1 and 20."));
            }
            if (limiar < 0 || limiar > 1) {
                throw new IllegalArgumentException(Idioma.t("O limiar de similaridade deve ficar entre 0 e 1.", "The similarity threshold must be between 0 and 1."));
            }
            filtro = filtro == null ? "" : filtro.strip();
        }
    }

    /** O resultado de indexar. */
    public record Indexacao(String modeloEmbedding, int documentos, int chunks, int dimensoes, long ms,
                            boolean jaIndexado) {
    }

    /** Um trecho recuperado. {@code score} é a similaridade (1 = idêntico); pode ser nulo se o store não a informa. */
    public record Trecho(int posicao, Double score, String texto, Map<String, String> metadados) {

        static Trecho de(int posicao, Document documento) {
            Map<String, String> metadados = new LinkedHashMap<>();
            documento.getMetadata().forEach((chave, valor) -> {
                if (!chave.equals("distance")) {
                    metadados.put(chave, String.valueOf(valor));
                }
            });
            return new Trecho(posicao, documento.getScore(), documento.getText(), metadados);
        }
    }

    public record Busca(String modeloEmbedding, String filtroInterpretado, List<Trecho> trechos, long ms) {
    }

    public record Linha(String papel, String texto) {
    }

    /**
     * @param comRag      a resposta do ChatClient com o advisor de RAG
     * @param semRag      a resposta do mesmo modelo sem contexto, para comparar (nula se não pedida)
     * @param recuperados os trechos que o advisor entregou ao prompt
     * @param promptAoModelo as mensagens que chegaram ao ChatModel na chamada com RAG
     * @param reescrita   a pergunta depois do {@code RewriteQueryTransformer} (nula se desligado)
     */
    public record Resposta(RespostaChat comRag, RespostaChat semRag, List<Trecho> recuperados,
                           List<Linha> promptAoModelo, String filtroInterpretado, String reescrita) {
    }

    /** Corta o corpus em chunks e grava no store do modelo de embedding. Repetir não regrava. */
    public Indexacao indexar(String provedor, String modelo) {
        String chave = chave(provedor, modelo);
        Indice existente = indices.get(chave);
        String modeloEfetivo = provedores.modeloEmbeddingEfetivo(provedor, modelo);
        if (existente != null) {
            return new Indexacao(modeloEfetivo, RegulamentosLab.documentos().size(), existente.chunks(),
                    existente.dimensoes(), existente.indexacaoMs(), true);
        }
        EmbeddingModel embeddings = provedores.embeddingModel(provedor, modelo);
        SimpleVectorStore store = SimpleVectorStore.builder(embeddings).build();
        TokenTextSplitter divisor = TokenTextSplitter.builder().withChunkSize(TOKENS_POR_CHUNK)
                .withMinChunkSizeChars(10).withMinChunkLengthToEmbed(1).withKeepSeparator(true).build();
        List<Document> documentos = RegulamentosLab.documentos();
        List<Document> chunks = divisor.apply(documentos);

        long inicio = System.nanoTime();
        store.add(chunks);
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        Indice indice = new Indice(store, chunks.size(), embeddings.dimensions(), ms);
        indices.put(chave, indice);
        return new Indexacao(modeloEfetivo, documentos.size(), chunks.size(), indice.dimensoes(), ms, false);
    }

    public boolean indexado(String provedor, String modelo) {
        return indices.containsKey(chave(provedor, modelo));
    }

    /** Só a recuperação: similaritySearch com topK, limiar e filtro. */
    public Busca buscar(String provedor, String modelo, Consulta consulta) {
        Indice indice = indiceDe(provedor, modelo);
        Filter.Expression filtro = interpretar(consulta.filtro());
        SearchRequest.Builder pedido = SearchRequest.builder().query(consulta.pergunta()).topK(consulta.topK());
        if (consulta.limiar() > 0) {
            pedido.similarityThreshold(consulta.limiar());
        }
        if (filtro != null) {
            pedido.filterExpression(filtro);
        }
        long inicio = System.nanoTime();
        List<Document> documentos = indice.store().similaritySearch(pedido.build());
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        return new Busca(provedores.modeloEmbeddingEfetivo(provedor, modelo), descrever(filtro), trechos(documentos), ms);
    }

    /** Responde com o advisor de RAG; com {@code comparar}, repete a pergunta sem contexto. */
    public Resposta perguntar(String provedorChat, String modeloChat, String provedorEmb, String modeloEmb,
                              Consulta consulta, boolean reescrever, boolean comparar) {
        Indice indice = indiceDe(provedorEmb, modeloEmb);
        Filter.Expression filtro = interpretar(consulta.filtro());   // erro de sintaxe para aqui, sem gastar chamada

        GravadorChatModel gravador = new GravadorChatModel(provedores.chatModel(provedorChat, modeloChat));
        ChatClient.Builder construtor = ChatClient.builder(gravador);

        VectorStoreDocumentRetriever recuperador = VectorStoreDocumentRetriever.builder()
                .vectorStore(indice.store())
                .topK(consulta.topK())
                .similarityThreshold(consulta.limiar())
                .build();
        RetrievalAugmentationAdvisor.Builder advisor = RetrievalAugmentationAdvisor.builder()
                .documentRetriever(recuperador)
                .queryAugmenter(ContextualQueryAugmenter.builder().allowEmptyContext(true).build());
        if (reescrever) {
            advisor.queryTransformers(RewriteQueryTransformer.builder()
                    .chatClientBuilder(ChatClient.builder(gravador))   // grava também a chamada de reescrita
                    .targetSearchSystem(Idioma.t("regulamentos de fundos de investimento", "investment fund regulations")).build());
        }

        long inicio = System.nanoTime();
        ChatClientResponse resposta = construtor.build().prompt()
                .options(provedores.opcoes(provedorChat, null, MAX_TOKENS))
                .system(Idioma.t("Você é o assistente da Lab DTVM. Responda só com base no contexto fornecido, em português, "
                        + "em até 4 frases, e diga qual fundo a resposta cobre.",
                        "You are the assistant of Lab DTVM. Answer only based on the provided context, in English, "
                        + "in up to 4 sentences, and say which fund the answer covers."))
                .user(consulta.pergunta())
                .advisors(advisor.build())
                .advisors(a -> {
                    if (filtro != null) {
                        a.param(VectorStoreDocumentRetriever.FILTER_EXPRESSION, consulta.filtro());
                    }
                })
                .call().chatClientResponse();
        long latenciaMs = (System.nanoTime() - inicio) / 1_000_000;

        ChatResponse chat = resposta.chatResponse();
        List<Document> recuperados = documentosDe(resposta);
        List<Linha> enviado = gravador.chamadas().isEmpty() ? List.of() : linhas(gravador.chamadas().getLast());
        String reescrita = null;
        if (reescrever && gravador.chamadas().size() > 1) {
            ChatResponse primeira = gravador.chamadas().getFirst().resposta();   // a 1ª ida ao modelo é a reescrita
            reescrita = primeira == null || primeira.getResult() == null ? null
                    : primeira.getResult().getOutput().getText();
        }

        RespostaChat semRag = null;
        if (comparar) {
            long inicioSem = System.nanoTime();
            ChatResponse sem = ChatClient.builder(provedores.chatModel(provedorChat, modeloChat)).build().prompt()
                    .options(provedores.opcoes(provedorChat, null, MAX_TOKENS))
                    .system(Idioma.t("Você é o assistente da Lab DTVM. Responda em português, em até 4 frases.",
                            "You are the assistant of Lab DTVM. Answer in English, in up to 4 sentences."))
                    .user(consulta.pergunta())
                    .call().chatResponse();
            semRag = RespostaChat.de(sem, (System.nanoTime() - inicioSem) / 1_000_000);
        }
        return new Resposta(RespostaChat.de(chat, latenciaMs), semRag, trechos(recuperados), enviado,
                descrever(filtro), reescrita);
    }

    @SuppressWarnings("unchecked")
    private static List<Document> documentosDe(ChatClientResponse resposta) {
        Object contexto = resposta.context().get(RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT);
        return contexto instanceof List<?> lista ? (List<Document>) lista : List.of();
    }

    private static List<Linha> linhas(GravadorChatModel.Chamada chamada) {
        return chamada.prompt().getInstructions().stream()
                .map(m -> new Linha(m.getMessageType().name(), m.getText())).toList();
    }

    private static List<Trecho> trechos(List<Document> documentos) {
        List<Trecho> trechos = new ArrayList<>();
        for (int i = 0; i < documentos.size(); i++) {
            trechos.add(Trecho.de(i + 1, documentos.get(i)));
        }
        return trechos;
    }

    private Filter.Expression interpretar(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            return parser.parse(texto);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(Idioma.t("Filtro inválido: " + texto
                    + ". Use a sintaxe de metadados, por exemplo  classe == 'Ações' && capitulo >= 3  "
                    + "(operadores ==, !=, >, >=, <, <=, in, nin, &&, ||, NOT).",
                    "Invalid filter: " + texto
                    + ". Use the metadata syntax, for example  classe == 'Ações' && capitulo >= 3  "
                    + "(operators ==, !=, >, >=, <, <=, in, nin, &&, ||, NOT)."));   // sem causa: Erros.descrever mostraria só a do ANTLR
        }
    }

    private static String descrever(Filter.Expression filtro) {
        return filtro == null ? null : filtro.toString();
    }

    private Indice indiceDe(String provedor, String modelo) {
        Indice indice = indices.get(chave(provedor, modelo));
        if (indice == null) {
            throw new IllegalStateException(Idioma.t("O corpus ainda não foi indexado com este modelo de embedding. "
                    + "Clique em \"Indexar\" primeiro.",
                    "The corpus has not been indexed with this embedding model yet. "
                    + "Click \"Indexar\" first."));
        }
        return indice;
    }

    private String chave(String provedor, String modelo) {
        return provedor + "|" + provedores.modeloEmbeddingEfetivo(provedor, modelo);
    }
}
