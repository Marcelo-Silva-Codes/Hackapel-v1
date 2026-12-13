package br.com.hackapel.web;

import br.com.hackapel.enchente.CenarioNaoEncontradoException;
import br.com.hackapel.previsao.PedidoInvalidoException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Transforma erros de entrada em respostas 400 claras, em português.
 *
 * @RestControllerAdvice = vale para todos os controllers. Sem isto, o Spring devolveria
 * uma mensagem genérica em inglês, difícil para quem usa a tela entender o que corrigir.
 */
@RestControllerAdvice
public class TratadorErros {

    /** Erros das anotações de validação (@NotBlank, @PositiveOrZero...) do corpo da requisição. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, Object> validacao(MethodArgumentNotValidException e) {
        Map<String, String> campos = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors()
                .forEach(erro -> campos.putIfAbsent(erro.getField(), erro.getDefaultMessage()));
        return Map.of("erro", "Dados do evento inválidos.", "campos", campos);
    }

    /** Valor fora da lista aceita (tipo ou região desconhecidos). */
    @ExceptionHandler(PedidoInvalidoException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, Object> pedidoInvalido(PedidoInvalidoException e) {
        return Map.of("erro", e.getMessage(), "campo", e.campo(), "valoresAceitos", e.valoresAceitos());
    }

    /** Cenário de enchente que não existe. */
    @ExceptionHandler(CenarioNaoEncontradoException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, Object> cenarioNaoEncontrado(CenarioNaoEncontradoException e) {
        return Map.of("erro", e.getMessage(), "cenariosValidos", e.idsValidos());
    }

    /** JSON malformado ou com tipo errado (ex.: texto no lugar de número). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, Object> jsonInvalido(HttpMessageNotReadableException e) {
        return Map.of("erro", "Corpo da requisição inválido: envie um JSON como "
                        + "{\"tipo\":\"vendaval\",\"regiao\":\"Sul\",\"desalojados\":120,\"desabrigados\":30}.",
                "campos", List.of("tipo", "regiao", "desalojados", "desabrigados"));
    }
}
