package com.gervasiodbjr.springailab.guardrails;

import com.gervasiodbjr.springailab.core.i18n.Idioma;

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
import java.util.stream.Stream;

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

    /** As mesmas promessas em inglês, para o guardrail de saída pegar a resposta quando a tela está em inglês. */
    static final List<String> PROMESSAS_EN = List.of("guaranteed return", "guaranteed yield", "guaranteed profit",
            "risk-free", "certain gain", "guarantee that", "we guarantee", "you will not lose");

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
                        ? new Guarda("MascaraCpf", Guarda.ENTRADA, ORDEM_MASCARA, "passou",
                    Idioma.t("nenhum CPF na mensagem", "no CPF in the message"))
                    : new Guarda("MascaraCpf", Guarda.ENTRADA, ORDEM_MASCARA, "alterou",
                    Idioma.t(trocas[0] + " CPF(s) trocado(s) por [CPF removido] antes de ir ao modelo",
                            trocas[0] + " CPF(s) replaced by [CPF removido] before going to the model")));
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
        /** A recusa que substitui a resposta; montada na hora porque o texto depende do idioma. */
        static String recusa() {
            return Idioma.t("Não posso prometer rentabilidade: fundos de investimento não têm retorno "
                    + "garantido. Posso explicar as regras e os riscos do fundo.",
                    "I can't promise returns: investment funds have no guaranteed return. "
                    + "I can explain the fund's rules and risks.");
        }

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
                        Idioma.t("a resposta do modelo não promete retorno", "the model's answer does not promise a return")));
                return resposta;
            }
            registro.accept(new Guarda("PromessaDeRetorno", Guarda.SAIDA, ORDEM_PROMESSA, "bloqueou",
                    Idioma.t("o modelo escreveu \"" + achado + "\": a resposta foi trocada por uma recusa",
                            "the model wrote \"" + achado + "\": the answer was replaced by a refusal")));
            return resposta.mutate()
                    .chatResponse(ChatResponse.builder().generations(List.of(GuardrailRefusal.generation(recusa()))).build())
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
        return Stream.concat(PROMESSAS.stream(), PROMESSAS_EN.stream()).filter(minusculo::contains).findFirst().orElse(null);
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
