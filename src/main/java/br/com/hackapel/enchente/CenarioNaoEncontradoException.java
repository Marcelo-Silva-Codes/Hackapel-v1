package br.com.hackapel.enchente;

import java.util.List;

/** Id de cenário que não existe. Vira resposta 404 no TratadorErros, com a lista de ids válidos. */
public class CenarioNaoEncontradoException extends RuntimeException {

    private final List<String> idsValidos;

    public CenarioNaoEncontradoException(String id, List<String> idsValidos) {
        super("Cenário não encontrado: '" + id + "'.");
        this.idsValidos = idsValidos;
    }

    public List<String> idsValidos() {
        return idsValidos;
    }
}
