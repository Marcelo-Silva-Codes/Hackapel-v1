package br.com.hackapel.previsao;

import java.util.List;

/**
 * Erro de entrada do usuário (ex.: tipo que não existe). Vira resposta 400 no TratadorErros,
 * com a lista de valores aceitos para o usuário corrigir.
 */
public class PedidoInvalidoException extends RuntimeException {

    private final String campo;
    private final List<String> valoresAceitos;

    public PedidoInvalidoException(String campo, String mensagem, List<String> valoresAceitos) {
        super(mensagem);
        this.campo = campo;
        this.valoresAceitos = valoresAceitos;
    }

    public String campo() {
        return campo;
    }

    public List<String> valoresAceitos() {
        return valoresAceitos;
    }
}
