package br.com.hackapel;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Ponto de entrada da aplicação.
 *
 * @SpringBootApplication liga a configuração automática do Spring e procura componentes
 * (@Service, @RestController...) dentro do pacote br.com.hackapel e subpacotes.
 * @ConfigurationPropertiesScan faz o Spring encontrar as classes que leem grupos de
 * propriedades do application.properties (ex.: as taxas de material por casa).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class HackapelApplication {

    public static void main(String[] args) {
        SpringApplication.run(HackapelApplication.class, args);
    }
}
