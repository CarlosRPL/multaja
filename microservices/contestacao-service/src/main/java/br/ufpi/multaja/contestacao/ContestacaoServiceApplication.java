package br.ufpi.multaja.contestacao;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication(scanBasePackages = "br.ufpi.multaja")
@EnableFeignClients
public class ContestacaoServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(ContestacaoServiceApplication.class, args);
    }
}
