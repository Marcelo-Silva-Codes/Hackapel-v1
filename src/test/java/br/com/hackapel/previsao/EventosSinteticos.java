package br.com.hackapel.previsao;

import br.com.hackapel.dados.Evento;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Gera eventos artificiais para TESTES, com uma regra conhecida entre entradas e casas.
 * Assim dá para conferir se o modelo e a validação se comportam como esperado.
 * (Não é usado pela aplicação; os dados reais vêm do Atlas.)
 */
final class EventosSinteticos {

    private EventosSinteticos() {
    }

    /**
     * Casas seguem log(1+casas) = 1 + 0,6·log(1+desalojados) + 0,3·log(1+desabrigados) + 0,5 se vendaval,
     * mais um ruído pequeno. Tipos e regiões se alternam para todas as categorias aparecerem
     * em todos os grupos da validação.
     */
    static List<Evento> gerar(int quantidade, long semente) {
        Random aleatorio = new Random(semente);
        List<Evento> eventos = new ArrayList<>();
        for (int i = 0; i < quantidade; i++) {
            String tipo = MontadorEntradas.TIPOS.get(i % MontadorEntradas.TIPOS.size());
            String regiao = MontadorEntradas.REGIOES.get(i % MontadorEntradas.REGIOES.size());
            int desalojados = aleatorio.nextInt(2000);
            int desabrigados = aleatorio.nextInt(500);
            double log = 1 + 0.6 * Math.log1p(desalojados) + 0.3 * Math.log1p(desabrigados)
                    + (tipo.equals("vendaval") ? 0.5 : 0) + aleatorio.nextGaussian() * 0.2;
            int casas = Math.max(1, (int) Math.round(Math.expm1(log)));
            eventos.add(new Evento(LocalDate.of(2020, 1, 1).plusDays(i), "Cidade " + i, "RS", regiao,
                    "43" + String.format("%05d", i), tipo, "Registro", desalojados, desabrigados, casas, 0, 0));
        }
        return eventos;
    }
}
