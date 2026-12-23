package com.gervasiodbjr.springailab.chat;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import com.gervasiodbjr.springailab.core.i18n.Idioma;

import java.util.List;

/**
 * Os dois advisors escritos para o Lab. Ambos implementam {@link BaseAdvisor}: o {@code before} mexe no request
 * que desce a cadeia e o {@code after} mexe na resposta que sobe. O {@code adviseCall} (que chama a cadeia entre os
 * dois) já vem pronto na interface.
 */
final class AdvisorsLab {

    private AdvisorsLab() {
    }

    /** Acrescenta ao system prompt as regras da Lab DTVM. Só atua no request. */
    static final class RegrasLab implements BaseAdvisor {

        /** Texto das regras, em método: o idioma é escolhido por requisição. */
        static String regras() {
            return Idioma.t("Regras da Lab DTVM: responda em português do Brasil, em no máximo 4 frases, "
                            + "e deixe claro que todos os dados do Lab são fictícios.",
                            "Lab DTVM rules: answer in English, in at most 4 sentences, "
                            + "and make clear that all the Lab's data is fictitious.");
        }

        private final int ordem;

        RegrasLab(int ordem) {
            this.ordem = ordem;
        }

        @Override
        public ChatClientRequest before(ChatClientRequest request, AdvisorChain chain) {
            return request.mutate().prompt(request.prompt().augmentSystemMessage(regras())).build();
        }

        @Override
        public ChatClientResponse after(ChatClientResponse response, AdvisorChain chain) {
            return response;
        }

        @Override
        public String getName() {
            return "regras-lab";
        }

        @Override
        public int getOrder() {
            return ordem;
        }
    }

    /** Anexa um aviso ao texto da resposta. Só atua na resposta. */
    static final class RodapeLab implements BaseAdvisor {

        /** Texto do rodapé, em método: o idioma é escolhido por requisição. */
        static String rodape() {
            return Idioma.t("\n\n— Lab DTVM · dados fictícios, não é recomendação de investimento.",
                            "\n\n— Lab DTVM · fictitious data, not investment advice.");
        }

        private final int ordem;

        RodapeLab(int ordem) {
            this.ordem = ordem;
        }

        @Override
        public ChatClientRequest before(ChatClientRequest request, AdvisorChain chain) {
            return request;
        }

        @Override
        public ChatClientResponse after(ChatClientResponse response, AdvisorChain chain) {
            ChatResponse original = response.chatResponse();
            if (original == null || original.getResult() == null) {
                return response;
            }
            Generation geracao = original.getResult();
            String texto = geracao.getOutput().getText() == null ? "" : geracao.getOutput().getText();
            Generation nova = new Generation(new AssistantMessage(texto + rodape()), geracao.getMetadata());
            ChatResponse alterada = ChatResponse.builder().from(original).generations(List.of(nova)).build();
            return response.mutate().chatResponse(alterada).build();
        }

        @Override
        public String getName() {
            return "rodape-lab";
        }

        @Override
        public int getOrder() {
            return ordem;
        }
    }
}
