package br.com.hackapel.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Libera o front (S.U.P.R.I., pasta front/) para chamar a API pelo navegador.
 *
 * Por quê: o front roda em outra porta (5173) e chama http://localhost:8080/api direto do navegador.
 * Sem esta liberação (CORS), o navegador bloqueia a resposta, mesmo com o back funcionando.
 * Só as origens listadas em "cors.origens" (application.yml) são liberadas, e só para /api/**.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final String[] origens;

    public CorsConfig(@Value("${cors.origens}") String[] origens) {
        this.origens = origens;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(origens)
                // GET/POST hoje; PATCH já fica liberado para o estoque (movimentar, resolver aviso).
                .allowedMethods("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*");
    }
}
