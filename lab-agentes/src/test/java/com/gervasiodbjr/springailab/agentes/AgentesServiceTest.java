package com.gervasiodbjr.springailab.agentes;

import com.gervasiodbjr.springailab.agentes.AgentesService.Execucao;
import com.gervasiodbjr.springailab.agentes.AgentesService.Padrao;
import com.gervasiodbjr.springailab.agentes.AgentesService.Passo;
import com.gervasiodbjr.springailab.agentes.AgentesService.Pedido;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Os quatro fluxos sobre um ChatModel roteirizado: o que o código decide com o que o modelo devolve. */
class AgentesServiceTest {

    private final AgentesService service = new AgentesService(null);
    private final List<String> sistemas = new CopyOnWriteArrayList<>();

    /** Um ChatModel que responde pelo texto do system prompt e guarda a ordem das chamadas. */
    private ChatClient cliente(Function<Prompt, String> respostas) {
        ChatModel modelo = prompt -> {
            sistemas.add(texto(prompt, MessageType.SYSTEM));
            return new ChatResponse(List.of(new Generation(new AssistantMessage(respostas.apply(prompt)))));
        };
        return ChatClient.builder(modelo).build();
    }

    private static String texto(Prompt prompt, MessageType tipo) {
        return prompt.getInstructions().stream().filter(m -> m.getMessageType() == tipo)
                .map(Message::getText).findFirst().orElse("");
    }

    private static Pedido pedido(Padrao padrao) {
        return new Pedido("x", "", padrao, "Pedi o resgate há 3 dias e o dinheiro não caiu.", 3, 8);
    }

    @Test
    void chainPassaASaidaDeUmPassoParaOSeguinte() {
        Execucao e = service.executar(cliente(p -> {
            String sistema = texto(p, MessageType.SYSTEM);
            if (sistema.contains("liste os fatos")) return "- resgate pedido há 3 dias";
            if (sistema.contains("escreva a resposta")) return "Rascunho prometendo o dinheiro amanhã";
            return "Texto final revisado";
        }), pedido(Padrao.CHAIN));

        assertThat(e.passos()).extracting(Passo::etapa).containsExactly(1, 2, 3);
        assertThat(e.passos().get(1).entrada()).contains("resgate pedido há 3 dias");
        assertThat(e.passos().get(2).entrada()).isEqualTo("Rascunho prometendo o dinheiro amanhã");
        assertThat(e.resposta()).isEqualTo("Texto final revisado");
    }

    @Test
    void chainParaNaPortaQuandoNaoHaPedido() {
        Execucao e = service.executar(cliente(p -> "NENHUM"), pedido(Padrao.CHAIN));

        assertThat(e.chamadas()).isEqualTo(1);
        assertThat(e.notas()).anyMatch(n -> n.contains("Porta da cadeia"));
    }

    @Test
    void roteamentoEscolheOPromptEspecializadoPelaCategoria() {
        Execucao e = service.executar(cliente(p -> {
            String sistema = texto(p, MessageType.SYSTEM);
            return sistema.contains("classifique") ? "{\"categoria\":\"COBRANCA\",\"justificativa\":\"taxa\"}"
                    : "Resposta do financeiro";
        }), pedido(Padrao.ROTEAMENTO));

        assertThat(e.passos()).hasSize(2);
        assertThat(sistemas.get(1)).contains("equipe do Financeiro");
        assertThat(e.resposta()).isEqualTo("Resposta do financeiro");
        assertThat(e.notas()).anyMatch(n -> n.contains("COBRANCA"));
    }

    @Test
    void paralelizacaoRodaTresAnalisesNaMesmaEtapaEDepoisAgrega() {
        Execucao e = service.executar(cliente(p -> {
            String sistema = texto(p, MessageType.SYSTEM);
            if (sistema.contains("aponte riscos")) return "risco: CVM";
            if (sistema.contains("estado emocional")) return "irritado";
            if (sistema.contains("ação operacional")) return "Operações verifica o resgate";
            return "Resposta final";
        }), pedido(Padrao.PARALELIZACAO));

        assertThat(e.passos()).extracting(Passo::etapa).containsExactly(1, 1, 1, 2);
        assertThat(e.passos().get(3).entrada()).contains("risco: CVM", "irritado", "Operações verifica o resgate");
        assertThat(e.resposta()).isEqualTo("Resposta final");
    }

    @Test
    void avaliadorOtimizadorRepeteAteANotaPassarEEnviaAsCriticas() {
        List<Integer> notas = new ArrayList<>(List.of(4, 9));
        Execucao e = service.executar(cliente(p -> {
            String sistema = texto(p, MessageType.SYSTEM);
            if (sistema.contains("avalie a resposta")) {
                return "{\"nota\":" + notas.removeFirst() + ",\"criticas\":[\"cite o próximo passo\"]}";
            }
            return "versão " + (sistemas.stream().filter(s -> s.contains("escreva a resposta")).count());
        }), pedido(Padrao.AVALIADOR_OTIMIZADOR));

        assertThat(e.passos()).hasSize(4);   // gerar, avaliar, gerar, avaliar
        assertThat(e.passos().get(2).entrada()).contains("Versão anterior:", "cite o próximo passo");
        assertThat(e.resposta()).isEqualTo("versão 2");
        assertThat(e.notas()).anyMatch(n -> n.contains("reprovada")).anyMatch(n -> n.contains("aprovada: nota 9"));
    }

    @Test
    void avaliadorOtimizadorTemTeto() {
        Execucao e = service.executar(cliente(p -> texto(p, MessageType.SYSTEM).contains("avalie a resposta")
                ? "{\"nota\":2,\"criticas\":[]}" : "tentativa"),
                new Pedido("x", "", Padrao.AVALIADOR_OTIMIZADOR, "Oi, resgate", 2, 8));

        assertThat(e.passos()).hasSize(4);
        assertThat(e.notas()).anyMatch(n -> n.contains("limite de 2 iterações"));
    }

    @Test
    void pedidoInvalidoEhRecusado() {
        assertThatThrownBy(() -> new Pedido("x", "", Padrao.CHAIN, " ", 3, 8)).hasMessageContaining("mensagem");
        assertThatThrownBy(() -> new Pedido("x", "", Padrao.CHAIN, "oi", 9, 8)).hasMessageContaining("iterações");
        assertThatThrownBy(() -> new Pedido("x", "", Padrao.CHAIN, "oi", 3, 11)).hasMessageContaining("nota");
    }
}
