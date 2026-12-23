package com.gervasiodbjr.springailab;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Português é o padrão; ?lang=en troca o menu e as telas para inglês. */
@SpringBootTest
class TelasEmInglesTests {

    @Autowired
    WebApplicationContext contexto;

    MockMvc mvc;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).build();
    }

    @Test
    void portuguesEhOPadrao() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Chat básico")));
    }

    @Test
    void inglesTrocaInicioEGravaCookie() throws Exception {
        mvc.perform(get("/").param("lang", "en")).andExpect(status().isOk())
                .andExpect(cookie().value("lab-idioma", "en"))
                .andExpect(content().string(containsString("Basic chat")))
                .andExpect(content().string(containsString("Fundamentals")));
    }

    @Test
    void inglesUsaAVarianteDaTela() throws Exception {
        mvc.perform(get("/modulos/chat-basico").param("lang", "en")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Changes from 1.x")));
    }
}
