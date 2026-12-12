# Previsão de materiais – HackaPel 2026 ("Pelotas Resiliente")

Back-end Java que, a partir de desastres climáticos anteriores do Brasil (Atlas Digital de Desastres), sugere para um novo evento quantas casas devem ser atingidas e quanto de cada material comprar, sempre com faixa mínima e máxima e com os eventos mais parecidos. A IA generativa só escreve a explicação: não calcula nem inventa números.

## Regras

- Pode fazer `git commit`. **Nunca fazer `git push`**: o push é feito manualmente pela equipe.
- Nunca commitar o `.env` nem chaves de API.
- Só software livre (regra do edital, item 7.4).
- Se algo travar, **não decidir sozinho por mock ou por dados simulados**: parar, explicar o problema e as opções, e perguntar ao Lucas. Mock só em parte secundária, marcado com `// MOCK:` e registrado em `docs/pendencias.md`.
- Antes de cada etapa grande, dizer o que vai ser feito. No fim de cada uma, dizer como testar (PowerShell, `Invoke-RestMethod`).
- Código comentado em português, explicando o porquê de cada trecho (o Lucas precisa explicar tudo para a banca).

## Stack

- Java 21, Spring Boot 3.5, Maven wrapper (`.\mvnw.cmd`), pacote `br.com.hackapel`.
- Apache Commons Math 3.6.1 (regressão linear). Nada de bibliotecas pesadas de ML: o modelo precisa ser explicável.
- Apache Commons CSV para ler os dados.
- IA: RestClient compatível com a API da OpenAI, apontando para o Groq (variáveis no `.env`, ver `.env.example`).
- Sem banco de dados: os dados vêm dos CSVs em `dados/`.

## Dados

- `dados/BD_Atlas_1991_2025_com_populacao.xlsx`: planilha original (fora do git, 84 MB).
- `python scripts/gerar_csv_eventos.py dados/BD_Atlas_1991_2025_com_populacao.xlsx` gera:
  - `dados/eventos_brasil_com_danos.csv`: 15.682 eventos (enxurrada, chuva_intensa, inundacao, vendaval, granizo, alagamento, tornado) com casas danificadas ou destruídas > 0;
  - `dados/populacao_municipios.csv`: população do Censo 2022 por `cod_ibge`.

## Comandos

- Testes: `.\mvnw.cmd test`
- Subir: `.\mvnw.cmd spring-boot:run` (porta 8080)
