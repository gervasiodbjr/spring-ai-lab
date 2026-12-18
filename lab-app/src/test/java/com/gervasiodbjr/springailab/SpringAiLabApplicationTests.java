package com.gervasiodbjr.springailab;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sobe o contexto inteiro (não precisa do Ollama rodando) e confere que as telas renderizam.
 * Nome e modelos do Ollama e as chaves são fixados aqui para o teste não depender do application.yaml
 * nem das variáveis de ambiente da máquina.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "lab.ai.provedores.ollama.nome=Ollama (local)",
        "lab.ai.provedores.ollama.base-url=http://127.0.0.1:1",
        "lab.ai.provedores.ollama.modelos=qwen3,llama3.2,gemma3",
        "lab.ai.provedores.openai.api-key=",
        "lab.ai.provedores.anthropic.api-key=",
        "lab.ai.provedores.gemini.api-key=",
        "lab.ai.provedores.openrouter.api-key="})
class SpringAiLabApplicationTests {

    @LocalServerPort
    int porta;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void paginaInicialListaOsModulos() throws Exception {
        String html = get("/");
        assertThat(html).contains("Chat básico", "Tool Search", "Session API");
    }

    @Test
    void telaDoChatBasicoRenderiza() throws Exception {
        assertThat(get("/modulos/chat-basico")).contains(".call()", ".stream()", "Diferença da 1.x");
    }

    @Test
    void telaListaOsProvedoresDoYamlEDesabilitaOsSemChave() throws Exception {
        String html = get("/modulos/chat-basico");
        assertThat(html).contains("Ollama (local)", "data-modelos=\"qwen3,llama3.2,gemma3\"", "class=\"js-modelo-lista\"",
                "OpenRouter — sem api-key", "Anthropic — sem api-key", "Google Gemini — sem api-key");
    }

    @Test
    void telaDaTrocaDeProvedorTemUmaColunaPorProvedorDisponivel() throws Exception {
        String html = get("/modulos/troca-provedor");
        assertThat(html).contains("Portable Model API", "Comparar", "+ coluna", "id=\"modelo-coluna\"");
        // Só o Ollama tem o que precisa (não exige chave): 1 coluna na grade + a do <template>.
        assertThat(html.split("class=\"coluna\"", -1)).hasSize(3);
    }

    @Test
    void colunaDeProvedorSemChaveMostraErroEAvisoDeTemperatura() throws Exception {
        String html = post("/modulos/troca-provedor/call",
                "provedor=anthropic&modelo=&system=&mensagem=Oi&temperatura=0.5&maxTokens=50");
        assertThat(html).contains("sem api-key", "temperatura não enviada");
    }

    @Test
    void telaDePromptsTrazOsExemplos() throws Exception {
        String html = get("/modulos/prompts");
        assertThat(html).contains("Prompt Templates", "Renderizar (sem chamar o modelo)", "data-id=\"resumo-fundo\"",
                "data-id=\"delimitadores\"", "&lt;variavel&gt;");
    }

    @Test
    void renderizarMontaAsMensagensSemChamarOModelo() throws Exception {
        String html = post("/modulos/prompts/renderizar",
                "system=Voc%C3%AA+atende+a+%7Bempresa%7D.&user=Ol%C3%A1%2C+%7Bnome%7D&delimitador=CHAVES"
                + "&var.empresa=Lab+DTVM&var.nome=Ana");
        assertThat(html).contains("SYSTEM", "Você atende a Lab DTVM.", "USER", "Olá, Ana");
    }

    @Test
    void variavelVaziaNaoEnviaNada() throws Exception {
        String html = post("/modulos/prompts/enviar",
                "provedor=ollama&modelo=&system=&user=Ol%C3%A1%2C+%7Bnome%7D&delimitador=CHAVES&var.nome=");
        assertThat(html).contains("Template inválido, nada foi enviado", "nome");
    }

    @Test
    void telaDeImagemEAudioListaOsModelosDeMidiaDoYaml() throws Exception {
        String html = get("/modulos/imagem-audio");
        assertThat(html).contains("ImageModel", "TextToSpeechModel", "TranscriptionModel",
                "data-modelos=\"gpt-image-2.6-flare,gpt-image-2,dall-e-3\"",
                "data-modelos=\"gpt-4o-transcribe,gpt-4o-mini-transcribe,whisper-1\"",
                "data-modelos=\"gemini-3.1-flash-image,gemini-3-pro-image,gemini-2.5-flash-image\"",
                "data-modelos=\"gemini-3.5-transcribe\"", "data-tipo=\"GEMINI\"",
                "OpenAI — sem api-key", "Google Gemini — sem api-key", "Exporte OPENAI_API_KEY ou GEMINI_API_KEY",
                "sage", "Kore", "verbose_json");
        // O OpenRouter (tipo openai) não tem midia no yaml: não aparece nos seletores de mídia.
        assertThat(html.substring(html.indexOf("Texto → imagem"))).doesNotContain("OpenRouter");
    }

    @Test
    void midiaSemChaveDevolveErroSemChamarNada() throws Exception {
        assertThat(post("/modulos/imagem-audio/imagem", "provedor=openai&modelo=&prompt=Um+escudo"))
                .contains("indisponível", "sem api-key");
        assertThat(post("/modulos/imagem-audio/fala", "provedor=gemini&modelo=&texto=Oi"))
                .contains("indisponível", "sem api-key");
        assertThat(post("/modulos/imagem-audio/fala", "provedor=ollama&modelo=&texto=Oi"))
                .contains("não tem TextToSpeechModel para OLLAMA");
    }

    @Test
    void telaDeFerramentasListaAsToolsComOSchema() throws Exception {
        String html = get("/modulos/ferramentas");
        assertThat(html).contains("Tool Calling", "consultarCotacao", "posicaoCliente", "minhaPosicao", "listarFundos",
                "JSON Schema que o modelo recebe", "data-id=\"contexto\"", "C003 · Carla Mendes", "Diferença da 1.x");
    }

    @Test
    void ferramentasSemChaveDevolveErro() throws Exception {
        assertThat(post("/modulos/ferramentas/enviar",
                "provedor=anthropic&modelo=&pergunta=Qual+a+cota%3F&ferramenta=consultarCotacao&cliente="))
                .contains("indisponível", "sem api-key");
    }

    @Test
    void telaDeToolSearchTemOCatalogoEOsModos() throws Exception {
        String html = get("/modulos/tool-search");
        assertThat(html).contains("ToolSearchToolCallingAdvisor", "51 ferramentas", "consultarTaxaSelic", "calcularComeCotas",
                "Comparar os dois", "LuceneToolIndex", "data-id=\"imposto\"");
    }

    @Test
    void toolSearchSemChaveDevolveErro() throws Exception {
        assertThat(post("/modulos/tool-search/enviar", "provedor=anthropic&modelo=&pergunta=Qual+a+cota%3F&modo=COMPARAR&indice=REGEX"))
                .contains("indisponível", "sem api-key");
    }

    @Test
    void catalogoTemOs23ModulosImplementados() {
        assertThat(com.gervasiodbjr.springailab.core.catalogo.ModuloLab.todos()).hasSize(23)
                .allMatch(com.gervasiodbjr.springailab.core.catalogo.ModuloLab::implementado);
    }

    private String post(String caminho, String formulario) throws Exception {
        HttpResponse<String> resposta = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(formulario)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(resposta.statusCode()).isEqualTo(200);
        return resposta.body();
    }

    private String get(String caminho) throws Exception {
        HttpResponse<String> resposta = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(resposta.statusCode()).isEqualTo(200);
        return resposta.body();
    }
}
