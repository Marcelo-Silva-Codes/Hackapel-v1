package br.com.hackapel.ia;

/** Falha ao obter texto da IA (sem chave, erro do servidor, tempo esgotado, resposta vazia...). */
public class LlmException extends RuntimeException {

    public LlmException(String mensagem) {
        super(mensagem);
    }

    public LlmException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
