package com.gervasiodbjr.springailab.core.catalogo;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Os 22 módulos (telas) do Lab mais o projeto final.
 *
 * @param numero       número do módulo no planejamento
 * @param slug         caminho da tela em /modulos/{slug}
 * @param titulo       nome da tela
 * @param recurso      recurso do Spring AI 2.1.x demonstrado
 * @param resumo       o que a tela faz
 * @param fase         fase de estudo
 * @param novoNo2x     true se o recurso é novo na 2.x
 * @param implementado true quando a tela já existe
 */
public record ModuloLab(int numero, String slug, String titulo, String recurso, String resumo,
                        Fase fase, boolean novoNo2x, boolean implementado) {

    private static final List<ModuloLab> TODOS = List.of(
            m(1, "chat-basico", "Chat básico", "ChatClient (sync e streaming)",
                    "Compara .call() com .stream() via SSE, mostra tokens e latência", Fase.FUNDAMENTOS, false, true),
            m(2, "troca-provedor", "Troca de provedor", "Portable Model API",
                    "O mesmo prompt em Ollama, OpenAI e Anthropic lado a lado", Fase.FUNDAMENTOS, false, true),
            m(3, "prompts", "Prompts e templates", "Prompt Templates",
                    "Editor de template com variáveis; system prompt versus user", Fase.FUNDAMENTOS, false, true),
            m(4, "saida-estruturada", "Saída estruturada", "Structured Output",
                    "Extrai os dados de uma nota de corretagem para um record Java", Fase.FUNDAMENTOS, false, true),
            m(5, "multimodal", "Multimodal", "Multimodality",
                    "Upload de imagem (comprovante, gráfico) e pergunta sobre ela", Fase.FUNDAMENTOS, false, true),
            m(15, "imagem-audio", "Imagem e áudio", "Image, TTS, Transcription",
                    "Gera imagem, transforma texto em áudio e transcreve áudio", Fase.FUNDAMENTOS, false, true),

            m(6, "ferramentas", "Ferramentas", "Tool Calling",
                    "Tools consultarCotacao e posicaoCliente; timeline das chamadas", Fase.FERRAMENTAS_E_ESTADO, false, true),
            m(7, "tool-search", "Muitas ferramentas", "Tool Search",
                    "Registra mais de 50 tools e mostra quais o modelo descobriu e usou", Fase.FERRAMENTAS_E_ESTADO, true, true),
            m(8, "confirmacao-tool", "Aprovação humana", "Tool Call Confirmation",
                    "A tool emitirOrdem pede um botão Aprovar antes de executar", Fase.FERRAMENTAS_E_ESTADO, true, true),
            m(9, "sessoes", "Conversas", "Session API (substitui o ChatMemory)",
                    "Sessões, log de eventos, compaction e recall, persistido por JDBC", Fase.FERRAMENTAS_E_ESTADO, true, true),
            m(10, "advisors", "Advisors", "Advisors",
                    "Liga e desliga advisors e mostra request e response antes e depois", Fase.FERRAMENTAS_E_ESTADO, false, true),

            m(11, "ingestao", "Ingestão (ETL)", "Document Readers e ETL",
                    "Upload de PDF, DOCX ou HTML, mostra chunks e metadados", Fase.DADOS, false, true),
            m(12, "rag", "RAG", "RAG modular + Vector Store",
                    "Perguntas sobre regulamentos com trechos, scores e filtro de metadados", Fase.DADOS, false, true),
            m(13, "cache-semantico", "Cache semântico", "Semantic Caching",
                    "Duas perguntas parecidas: hit no cache e economia de chamada", Fase.DADOS, true, true),
            m(14, "embeddings", "Embeddings", "Embedding Model",
                    "Heatmap de similaridade entre frases", Fase.DADOS, false, true),

            m(17, "decision", "Decision", "Decision",
                    "Classificar um ticket de suporte", Fase.INTEGRACAO, true, true),
            m(18, "agentes", "Agentes", "Workflow patterns",
                    "Chain, routing, parallelization e evaluator-optimizer", Fase.INTEGRACAO, false, true),
            m(19, "mcp-client", "MCP client", "MCP Boot Starters",
                    "Conecta a servidores MCP externos e usa as tools deles", Fase.INTEGRACAO, false, true),
            m(20, "mcp-server", "MCP server", "MCP Java Annotations",
                    "Expõe as tools do Lab como servidor MCP", Fase.INTEGRACAO, false, true),

            m(16, "guardrails", "Moderação e guardrails", "Moderation + Resilience and Safety",
                    "Entradas proibidas, retry e guardrails bloqueando conteúdo", Fase.PRODUCAO, false, false),
            m(21, "observabilidade", "Observabilidade", "Observability",
                    "Traces do ChatClient, advisors e tool calls (Micrometer + Grafana/Tempo)", Fase.PRODUCAO, false, false),
            m(22, "avaliacao", "Avaliação", "Evaluation and Testing",
                    "Evaluators de relevância e alucinação, testes com Testcontainers", Fase.PRODUCAO, false, false),

            m(23, "agente-final", "Agente da administradora", "RAG + tools + Session + MCP",
                    "Junta RAG, tools com confirmação, Session API e MCP num só fluxo", Fase.PROJETO_FINAL, false, false));

    private static ModuloLab m(int numero, String slug, String titulo, String recurso, String resumo,
                               Fase fase, boolean novo, boolean implementado) {
        return new ModuloLab(numero, slug, titulo, recurso, resumo, fase, novo, implementado);
    }

    public static List<ModuloLab> todos() {
        return TODOS;
    }

    public static List<ModuloLab> daFase(Fase fase) {
        return TODOS.stream().filter(modulo -> modulo.fase() == fase).toList();
    }

    public static Optional<ModuloLab> porSlug(String slug) {
        return TODOS.stream().filter(modulo -> modulo.slug().equals(slug)).findFirst();
    }

    public static List<Fase> fases() {
        return Arrays.asList(Fase.values());
    }
}
