package com.gervasiodbjr.springailab;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Ponto de entrada. O scan cobre com.gervasiodbjr.springailab.*, incluindo os serviços dos módulos lab-*. */
@SpringBootApplication
public class SpringAiLabApplication {

    public static void main(String[] args) {
        SpringApplication.run(SpringAiLabApplication.class, args);
    }
}
