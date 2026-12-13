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
| `scripts/gerar_enchente.py` | `enchente_cenarios.csv`, `enchente_microrregioes.csv`, `enchente_equipamentos.csv`, `enchente_camadas.geojson` |
| `scripts/calcular_taxas_enchente.py` | `taxas_enchente.csv` (materiais para famílias atingidas, por casa, compras de prefeituras do RS em enchentes) |

## Lista de compras por nível de severidade (o que o sistema entrega no fim)

- `POST /api/previsao/antecipada` com `{"tipo":"enchente","data":"AAAA-MM-DD","avisoInmet":"laranja"}`. Só enchente em Pelotas.
- Devolve a previsão pela água e os 5 níveis (verde, amarelo, laranja, vermelho, roxo); `nivelMaisProvavel` = o aviso informado ou o nível equivalente à previsão, se for mais grave. Cada nível = um cenário do mapa (`enchente.niveis` no `application.yml`), com casas exatas.
- Cada nível tem duas listas:
  - `abrigo`: compras de Pelotas 2024 × (casas ÷ 10.680). Só materiais com `codigo` no `application.yml` (a lona ficou de fora). Colchão e lanche usam `por-pessoa` (necessidade: 1 colchão e 2 lanches/dia por pessoa no abrigo); o lanche tem `por-dia` (× 15 dias).
  - `familiasAtingidas`: famílias atingidas (8.000 em 2024 × casas ÷ 10.680) × regra de cada item em `enchente.familias.itens`: Portaria SDS-PE 2976/2025 (cesta, kit de higiene e 20 L de água por família a cada 15 dias, kit de limpeza por casa, 2 lençóis por pessoa fora de casa) cobertor e travesseiro = 1 por pessoa fora de casa; fralda (`por-bebe`) = bebês de 0 a 2 anos (3,04%, Censo 2022) × 6 por dia × 15 dias ÷ 30 por pacote. A regra `taxa-rs` (mediana das compras de prefeituras do RS em `dados/gerados/taxas_enchente.csv`, gerado por `scripts/calcular_taxas_enchente.py`; água em litros; P25/P75) não é usada hoje, só fica como opção e conferência.
- **Previsão principal (`previsao` na resposta)**: `enchente/PrevisaoPelaAgua.java`. Nível do São Gonçalo/Lagoa → casas por uma reta entre o nível sem casas e o pico de 2024 (10.680 casas), com faixa pelos picos publicados; chuva → dias de atendimento (15 até 50 mm, +5 a cada 50 mm). Casas → pessoas → as mesmas listas dos níveis. Config em `enchente.previsao-agua`. Se a previsão equivaler a um nível mais grave que o aviso, o `nivelMaisProvavel` sobe. **Modelo treinado (XGBoost, `antes/PrevisaoDanos.java`)**: treinado ao subir o servidor, com regra de monotonia (mais chuva = mais casas); pela chuva, mês e histórico de Pelotas prevê as casas DANIFICADAS (faixa 10–90% e 3 eventos parecidos) em `previsao.danos`. Define a reposição (kit de limpeza por casa danificada; lençol, cobertor e travesseiro por pessoa dessas casas), limitada às casas atingidas pela água.
- Código em `enchente/PlanoAntecipadoService.java`.

## Plano de resposta a enchente em Pelotas (cenários do mapa)

- `python scripts/gerar_enchente.py`: cruza os 165.896 domicílios com as áreas baixas (Decreto 7.072/2025, KML em `dados/pelotas/`) e as 107 microrregiões; localiza UBS, escolas e hospitais. **Confere os números da apresentação oficial e para se algum não bater.** Gera `dados/gerados/enchente_*.csv` e `enchente_camadas.geojson`.
- Geometria (ponto em polígono com buracos, haversine) em `scripts/geometria.py`; testes: `python -m unittest discover -s scripts -p "test_*.py"`.
- Cenários: `cota_0_2_fora_dique`, `abaixo_4_fora_dique`, `cota_0_2`, `igual_2024` (dados reais) e `abaixo_4`. Pessoas e materiais = 2024 × (casas ÷ 10.680), arredondado para cima.
- Calibração de 2024 (pessoas e compras do LicitaCon) em `src/main/resources/application.yml` (YAML porque tem acento; `.properties` é lido como ISO-8859-1).
- API: `GET /api/enchente/cenarios`, `GET /api/enchente/cenarios/{id}`, `GET /api/enchente/camadas` (GeoJSON).
- A previsão "antes do evento" para outros tipos (parte 4 do plano anterior) está **pausada**.

## Modelos

- **Durante o evento** (`previsao/`): regressão linear em log com desalojados e desabrigados (`POST /api/previsao`).
- **Antes do evento** (`antes/`): Gradient Boosting (XGBoost via Tribuo) com tipo, região, mês, população, histórico do município (só eventos anteriores) e clima. Comparação: `.\mvnw.cmd -q compile exec:java "-Dexec.mainClass=br.com.hackapel.antes.CompararModelosAntes"`.
- Taxas de material por casa: `previsao/TaxasCompras.java`, mediana das compras reais (`eventos_x_compras.csv`).

## Sistema completo (S.U.P.R.I.)

- **Previsão** (este projeto, raiz): porta 8080. CORS liberado para o front em `cors.origens` (`application.yml`).
- **Estoque** (`estoque-api/`, código do colega, Spring Boot 4.2 + PostgreSQL `hackapel_db` + Gemini): porta 8081. Materiais, avisos de compra (`/api/avisos/ia-local` recebe as sugestões da previsão) e notas fiscais. Senha do banco só por variável de ambiente (`ESTOQUE_DB_PASSWORD`). Mexer o mínimo no código dele.
- **Front** (`front/`, TanStack/Lovable): porta 5173. Chama a previsão em `VITE_API_URL` (8080) e o estoque em `VITE_ESTOQUE_URL` (8081). Cruza previsão × estoque no navegador (nomes comparados sem acento/espaço: "Cesta básica" = `cesta_basica`). Regras em `front/src/lib/supri/dominio.ts`; testes: `npx vitest run` dentro de `front/`.

## Comandos

- Testes: `.\mvnw.cmd test`
- Subir: `.\mvnw.cmd spring-boot:run` (porta 8080)
- Estoque: em `estoque-api/`, `.\mvnw.cmd spring-boot:run` (porta 8081; com senha no PostgreSQL, antes `$env:ESTOQUE_DB_PASSWORD="..."`). Lê a chave do Groq do `.env` da raiz para a nota fiscal.
- Estoque simulado (MOCK) para a demo: `python scripts/popular_estoque_demo.py` (com os dois backs no ar).
- Front: em `front/`, `npm run dev` (porta 5173)
