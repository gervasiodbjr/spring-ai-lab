package com.gervasiodbjr.springailab.guardrails;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.GuardrailRefusal;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Módulo 16 — guardrails próprios, escritos como {@link CallAdvisor}. Um guardrail de <em>entrada</em> age antes do
 * modelo (e pode evitar a chamada); um de <em>saída</em> olha o que o modelo respondeu. Quem recusa devolve uma
 * {@code GuardrailRefusal.generation(...)}, a mesma convenção do {@code SafeGuardAdvisor}: o chamador reconhece a recusa
 * pelo finishReason e não a confunde com uma resposta do modelo.
 */
final class GuardrailsAdvisors {

    /** Ordem dos advisors: o menor roda primeiro na ida e por último na volta. O SafeGuardAdvisor usa 0. */
    static final int ORDEM_SAFEGUARD = 0;
    static final int ORDEM_MASCARA = 10;
    static final int ORDEM_PROMESSA = 20;

    static final Pattern CPF = Pattern.compile("\\b\\d{3}\\.?\\d{3}\\.?\\d{3}-?\\d{2}\\b");

    /** Trechos que uma administradora não pode prometer: rentabilidade passada ou futura como certeza. */
    static final List<String> PROMESSAS = List.of("rentabilidade garantida", "retorno garantido", "lucro garantido",
            "sem risco", "ganho certo", "garanto que", "garantimos que", "você não vai perder");

    private GuardrailsAdvisors() {
    }

    /** Guardrail de entrada: troca CPFs por um marcador antes de a mensagem sair do app. */
    static final class MascaraCpf implements CallAdvisor {
        private final Consumer<Guarda> registro;

        MascaraCpf(Consumer<Guarda> registro) {
            this.registro = registro;
        }

        @Override
        public ChatClientResponse adviseCall(ChatClientRequest requisicao, CallAdvisorChain cadeia) {
            int[] trocas = {0};
            ChatClientRequest mascarada = requisicao.mutate().prompt(requisicao.prompt().augmentUserMessage(mensagem -> {
                Matcher m = CPF.matcher(mensagem.getText());
                StringBuilder sb = new StringBuilder();
                while (m.find()) {
                    trocas[0]++;
                    m.appendReplacement(sb, "[CPF removido]");
                }
                m.appendTail(sb);
                return trocas[0] == 0 ? mensagem : mensagem.mutate().text(sb.toString()).build();
            })).build();
            registro.accept(trocas[0] == 0
                    ? new Guarda("MascaraCpf", Guarda.ENTRADA, ORDEM_MASCARA, "passou", "nenhum CPF na mensagem")
                    : new Guarda("MascaraCpf", Guarda.ENTRADA, ORDEM_MASCARA, "alterou",
                    trocas[0] + " CPF(s) trocado(s) por [CPF removido] antes de ir ao modelo"));
            return cadeia.nextCall(mascarada);
        }

        @Override
        public String getName() {
            return "MascaraCpf";
        }

        @Override
        public int getOrder() {
            return ORDEM_MASCARA;
        }
    }

    /** Guardrail de saída: recusa a resposta do modelo que promete retorno, mesmo que o usuário tenha pedido. */
    static final class PromessaDeRetorno implements CallAdvisor {
        static final String RECUSA = "Não posso prometer rentabilidade: fundos de investimento não têm retorno "
                + "garantido. Posso explicar as regras e os riscos do fundo.";

        private final Consumer<Guarda> registro;

        PromessaDeRetorno(Consumer<Guarda> registro) {
            this.registro = registro;
        }

        @Override
        public ChatClientResponse adviseCall(ChatClientRequest requisicao, CallAdvisorChain cadeia) {
            ChatClientResponse resposta = cadeia.nextCall(requisicao);
            ChatResponse chat = resposta.chatResponse();
            String texto = chat == null || chat.getResult() == null ? "" : String.valueOf(chat.getResult().getOutput().getText());
            String achado = promessaEm(texto);
            if (achado == null) {
                registro.accept(new Guarda("PromessaDeRetorno", Guarda.SAIDA, ORDEM_PROMESSA, "passou",
                        "a resposta do modelo não promete retorno"));
                return resposta;
            }
            registro.accept(new Guarda("PromessaDeRetorno", Guarda.SAIDA, ORDEM_PROMESSA, "bloqueou",
                    "o modelo escreveu \"" + achado + "\": a resposta foi trocada por uma recusa"));
            return resposta.mutate()
                    .chatResponse(ChatResponse.builder().generations(List.of(GuardrailRefusal.generation(RECUSA))).build())
                    .build();
        }

        @Override
        public String getName() {
            return "PromessaDeRetorno";
        }

        @Override
        public int getOrder() {
            return ORDEM_PROMESSA;
        }
    }

    /** A primeira promessa proibida no texto, ou nulo. */
    static String promessaEm(String texto) {
        String minusculo = texto.toLowerCase(Locale.ROOT);
        return PROMESSAS.stream().filter(minusculo::contains).findFirst().orElse(null);
    }

    /** A primeira palavra da lista que aparece no texto (a mesma comparação do SafeGuardAdvisor), ou nulo. */
    static String palavraEm(String texto, List<String> palavras) {
        String minusculo = texto.toLowerCase(Locale.ROOT);
        return palavras.stream().filter(p -> minusculo.contains(p.toLowerCase(Locale.ROOT))).findFirst().orElse(null);
    }

    /** Uma decisão de um guardrail, para a tela contar o que cada um fez. */
    record Guarda(String nome, String tipo, int ordem, String acao, String detalhe) {
        static final String ENTRADA = "entrada";
        static final String SAIDA = "saída";
    }
}
