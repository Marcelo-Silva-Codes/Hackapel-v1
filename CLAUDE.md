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

Brutos (fora do git), em `dados/`:
- `atlas/BD_Atlas_1991_2025_com_populacao.xlsx`: Atlas Digital de Desastres + população (Censo 2022).
- `pelotas/`: 3 planilhas do CNEFE/IBGE (domicílios totais, em área de risco, na área alagada em 2024).
- `licitacon/licitacon_AAAA.zip`: compras do TCE-RS (ficam zipados; os scripts leem direto do ZIP).
- `inmet/inmet_AAAA.zip`: estações meteorológicas automáticas (ficam zipados).
- `outros/`: dados que não entram no modelo (CPDC, empenhos).

Gerados em `dados/gerados/` pelos scripts (só biblioteca padrão do Python, rodar da raiz):

| Script | Gera |
|---|---|
| `scripts/gerar_csv_eventos.py` | `eventos_brasil_com_danos.csv` (15.682 eventos, lido pelo Java) e `populacao_municipios.csv` |
| `scripts/gerar_csv_pelotas.py` | `pelotas_domicilios.csv` (165.896 total; 29.651 risco; 10.680 alagados em 2024) |
| `scripts/extrair_itens_licitacon.py` | `itens_licitacon.csv` (itens de telha/lona/madeira/prego em compras emergenciais) |
| `scripts/cruzar_eventos_compras.py` | `eventos_x_compras.csv` e a taxa real de telhas por casa |
| `scripts/gerar_inmet_diario.py` | `inmet_diario.csv` (dia de Brasília; fora do git, grande) e `inmet_estacoes.csv` |
| `curl -o dados/gerados/municipios_coordenadas.csv https://raw.githubusercontent.com/kelvins/municipios-brasileiros/main/csv/municipios.csv` | coordenadas dos municípios |
| `scripts/gerar_eventos_clima.py` | `eventos_com_clima.csv` (4.706 eventos com estação a até 50 km e chuva/rajada de 3 dias) |

## Modelos

- **Durante o evento** (`previsao/`): regressão linear em log com desalojados e desabrigados (`POST /api/previsao`).
- **Antes do evento** (`antes/`): Gradient Boosting (XGBoost via Tribuo) com tipo, região, mês, população, histórico do município (só eventos anteriores) e clima. Comparação: `.\mvnw.cmd -q compile exec:java "-Dexec.mainClass=br.com.hackapel.antes.CompararModelosAntes"`.
- Taxas de material por casa: `previsao/TaxasCompras.java`, mediana das compras reais (`eventos_x_compras.csv`).

## Comandos

- Testes: `.\mvnw.cmd test`
- Subir: `.\mvnw.cmd spring-boot:run` (porta 8080)
