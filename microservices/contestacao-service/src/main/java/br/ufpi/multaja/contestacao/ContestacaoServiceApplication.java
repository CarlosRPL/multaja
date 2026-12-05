package br.ufpi.multaja.contestacao;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "br.ufpi.multaja")
public class ContestacaoServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(ContestacaoServiceApplication.class, args);
    }
}
