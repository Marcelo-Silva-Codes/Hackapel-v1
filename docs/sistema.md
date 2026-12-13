# S.U.P.R.I. – Sistema Unificado de Previsão, Resguardo e Insumos

Defesa Civil de Pelotas · HackaPel 2026 ("Pelotas Resiliente")

Este documento tem duas partes:

- **Parte 1 – Visão geral:** o problema, o que o sistema faz, de onde vêm os números e as limitações. Escrita para a banca e para quem não vai mexer no código.
- **Parte 2 – Parte técnica:** arquitetura, endpoints, configuração, como rodar e testar. Escrita para a equipe.

---

# Parte 1 – Visão geral

## 1. O problema

Na enchente de maio de 2024, Pelotas teve 10.680 casas na área alagada, 683 pessoas em abrigos no pico e 8.000 famílias no Auxílio Reconstrução. As compras de emergência foram feitas durante o evento, com pressa, sem saber de antemão quanto de cada material seria necessário.

A pergunta que o sistema responde: **quando chega um alerta de enchente, quanto de cada material a Defesa Civil precisa ter, quanto já tem e quanto falta comprar?**

## 2. O que o sistema faz

São três coisas, numa só tela:

1. **Previsão de compras pelo nível da água.** O gestor informa o nível previsto do Canal São Gonçalo e da Lagoa dos Patos e a chuva prevista. O sistema prevê quantas casas e pessoas serão atingidas e o que comprar: o que montar nos abrigos e o que entregar às famílias. Cada centímetro de água e cada milímetro de chuva mudam a lista. Os 5 níveis do mapa de cotas aparecem junto, para comparar.
2. **Cruzamento com o estoque.** Para cada material: o necessário, o saldo em estoque e quanto **falta comprar**. Com um clique, as faltas viram **avisos de compra**.
3. **Entrada de material por nota fiscal.** O gestor envia a nota (XML, PDF ou foto), o sistema lê os itens, o gestor confere e confirma, e o estoque e os avisos se atualizam sozinhos.

A decisão de compra é sempre do gestor. O sistema sugere, mostra de onde vem cada número e não compra nada sozinho.

## 3. Como o gestor usa

1. Na aba **Plano de Enchente e Compras**, preenche a data prevista, o aviso (ex.: laranja), o nível previsto do Canal São Gonçalo e da Lagoa dos Patos, e a chuva prevista. Clica em **Calcular**.
2. O sistema mostra a **previsão pelo nível da água**: casas atingidas (com faixa mínima e máxima), pessoas atingidas, pessoas em abrigos, famílias atendidas e dias de atendimento. Abaixo, duas tabelas: **Para os abrigos** e **Para as famílias atingidas**, com necessário, saldo e falta.
3. Pode clicar nos 5 níveis do mapa para comparar ("e se for igual a 2024?"), sem refazer a consulta, e voltar à previsão.
4. Clica em **Gerar avisos de compra**: cada material com falta vira um aviso na aba de estoque.
5. Na aba **Estoque, Avisos e Notas Fiscais**, acompanha os avisos, ajusta o estoque e dá entrada nas compras pela nota fiscal.

## 4. A previsão pelo nível da água (o principal)

Em Pelotas, a enchente vem da água que sobe pela Lagoa dos Patos e pelo Canal São Gonçalo. A previsão segue três passos:

1. **Nível da água → casas atingidas.** Cada régua tem dois pontos reais:
   - **o nível em que ainda não há casas alagadas:** São Gonçalo 2,10 m (cota de atenção, Prefeitura); Lagoa 1,70 m (cota de inundação);
   - **o pico de 2024, com 10.680 casas na mancha:** São Gonçalo 3,04 m (Prefeitura) — notícias citam também 3,06 m e 3,10 m; Lagoa 2,88 m (CNN Brasil).

   Entre os dois pontos, as casas crescem em linha reta, cerca de 114 casas por centímetro no São Gonçalo. Acima do pico, a reta continua até o limite do mapa (38.166 casas abaixo de 4 m). A **faixa mínima e máxima** sai dos diferentes valores publicados para o pico de 2024. Com as duas réguas informadas, vale a que indica mais casas (na dúvida, sobra).
2. **Casas → pessoas.** São 2,48 moradores por casa (Censo 2022) e as proporções de 2024 para abrigo, famílias e pessoas fora de casa. Em paralelo, o **modelo treinado** prevê, pela chuva, quantas dessas casas serão danificadas (ver abaixo).
3. **Chuva → dias de atendimento.** Até 50 mm, 15 dias. Cada 50 mm a mais, ou fração, soma 5 dias. Mais dias significa mais lanches, mais fraldas e mais entregas de cesta, kit de higiene e água (1 entrega a cada 15 dias).

| São Gonçalo (chuva 40 mm) | Casas (faixa) | Pessoas em abrigos | Cestas básicas | Nível equivalente |
|---|---|---:|---:|---|
| 2,20 m | 1.113 (1.068–1.137) | 72 | 834 | verde |
| 2,60 m | 5.563 (5.340–5.681) | 356 | 4.168 | laranja |
| 3,06 m (pico de 2024) | 10.680 (10.253–10.908) | 683 | 8.000 | vermelho |

**O modelo treinado (XGBoost) prevê o dano.** Água na porta não é o mesmo que casa danificada. O projeto treinou um XGBoost (Gradient Boosting) com 4.706 desastres do Brasil que têm clima medido pelo INMET (Atlas Digital de Desastres). As entradas são tipo, mês, população, histórico de desastres do município e chuva; o alvo são as **casas danificadas ou destruídas**.

- **Com que dados ele roda:** para uma inundação em Pelotas, usa a chuva prevista, o mês e o histórico do município, e prevê as casas danificadas com faixa de 10–90% e os 3 eventos passados mais parecidos.
- **O que ele define na lista:** os itens de **reposição**: 1 kit de limpeza por casa danificada e lençol (2), cobertor e travesseiro por pessoa dessas casas. O total fica limitado às casas atingidas pela água (sem água, sem dano).
- **Regra de monotonia:** sem ela, o modelo previa **menos** casas com **mais** chuva (192 casas com 0 mm, 95 com 100 mm), porque as árvores aprendiam ruído dos poucos eventos com clima. Com a regra (chuva, rajada, população e histórico só podem aumentar a previsão), ele passou a prever 106 casas com 0 mm, 116 com 100 mm e 381 com 300 mm.
- **Honestidade com a banca:** a faixa é larga (com 100 mm, de 12 a 965 casas), porque o modelo explica pouco na validação. Por isso ele não decide sozinho quantas pessoas serão atingidas: essa parte vem do mapa de Pelotas.

**O nível mais provável** é o do aviso informado ou, se a previsão pela água for mais grave, o nível do mapa mais parecido com ela. Ele nunca baixa o nível escolhido pelo gestor.

## 5. Os 5 níveis (cenários do mapa)

Cada nível corresponde a uma área de alagamento do mapa oficial de cotas de Pelotas (Decreto Municipal 7.072/2025). As casas de cada área foram contadas no endereço exato de cada domicílio (CNEFE/IBGE, Censo 2022).

| Nível | Área alagada | Casas | Pessoas em abrigos | Famílias atendidas | Pessoas fora de casa |
|---|---|---:|---:|---:|---:|
| Verde | nenhuma | 0 | 0 | 0 | 0 |
| Amarelo | faixa de 0 a 2 m, fora do dique | 2.480 | 159 | 1.858 | 465 |
| Laranja | abaixo de 4 m, fora do dique (o dique segura) | 5.861 | 375 | 4.391 | 1.098 |
| Vermelho | igual à enchente de 2024 | 10.680 | 683 | 8.000 | 2.000 |
| Roxo | abaixo de 4 m, dentro e fora do dique (o dique falha) | 38.166 | 2.441 | 28.589 | 7.148 |

Pessoas em abrigos, famílias e pessoas fora de casa são os números reais de 2024 (683, 8.000 e 2.000), proporcionais às casas de cada nível e arredondados para cima.


## 6. De onde vem cada quantidade

As quantidades abaixo consideram **15 dias de atendimento** (a duração do contrato de lanches de 2024), o padrão até 50 mm de chuva.

### Para os abrigos

| Material | Regra | Vermelho (=2024) |
|---|---|---:|
| Colchão | 1 por pessoa no abrigo | 683 |
| Lanche | 2 por pessoa por dia × 15 dias | 20.490 |
| Sabão em pó, água sanitária, detergente, pano | compras de Pelotas em 2024, proporcionais às casas | 1.000 cada |
| Esponja | idem | 2.000 PAC |
| Gás GLP 13 kg, chuveiro, bota de borracha | idem | 100 cada |

As compras de 2024 vêm do LicitaCon (TCE-RS), conferidas item a item. No vermelho, o lanche dá 20.490, e em 2024 foram contratados 21.000 (1.400 por dia × 15 dias).

### Para as famílias atingidas

| Material | Regra | Fonte | Vermelho |
|---|---|---|---:|
| Cesta básica | 1 por família a cada 15 dias | Portaria GAB/SDS 2976/2025 | 8.000 |
| Kit de higiene | 1 por família a cada 15 dias | idem | 8.000 |
| Água mineral | 20 L por família a cada 15 dias | idem | 160.000 L |
| Kit de limpeza | 1 por casa **danificada** (modelo XGBoost) | idem | depende da chuva |
| Lençol | 2 por pessoa das casas danificadas | idem | depende da chuva |
| Cobertor, travesseiro | 1 por pessoa das casas danificadas | decisão da equipe | depende da chuva |
| Fralda | bebês de 0 a 2 anos × 6 por dia × 15 dias, em pacotes de 30 | Censo 2022 + estimativa | 1.812 PAC |

Detalhes das regras:

- **A portaria** é da Defesa Civil de Pernambuco. Não existe norma federal com quantidades de ajuda humanitária, e esta é uma norma pública brasileira em vigor. Ela conta "1 para cada fração de até 4 pessoas da família"; em Pelotas são **2,48 moradores por domicílio** (IBGE, Censo 2022), ou seja, 1 por família.
- **A fralda:** 3,04% da população de Pelotas tem de 0 a 2 anos (IBGE, Censo 2022). No vermelho isso dá 604 bebês.

## 7. Estoque, avisos e nota fiscal

- **Avisos de compra** vêm de duas fontes:
  - **Da previsão:** botão no plano. A quantidade sugerida é a falta, e a faixa vai da falta no nível abaixo até a falta no nível acima.
  - **De estoque baixo:** quando o saldo chega ao mínimo.
- **Os avisos se atualizam sozinhos:**
  - quando entra material, a quantidade é descontada do aviso da previsão, que fecha quando a compra é coberta;
  - o aviso de estoque baixo fecha quando o saldo passa do mínimo;
  - cada mudança automática fica anotada no aviso.
- **A nota fiscal** é lida assim:
  - **XML da NF-e:** leitura direta, exata e sem IA.
  - **PDF (DANFE):** o texto é extraído e uma IA organiza os itens.
  - **Foto:** uma IA que lê imagens.
- **Depois da leitura:**
  - cada item é ligado ao material da previsão (ex.: "CESTA BASICA 25KG" vira cesta básica);
  - a unidade é convertida para a do estoque (ex.: 300 garrafas de 5 L viram 1.500 L);
  - **o gestor confere e corrige antes de confirmar**, e só a confirmação mexe no estoque.

**Uso de IA:** a IA só **lê** o texto da nota e organiza os itens. Ela não calcula quantidades de compra nem inventa números. Todas as quantidades do plano vêm de regras explícitas e de dados públicos. A IA usada é do Groq (modelos abertos: gpt-oss e Qwen).

## 8. O que é dado real, o que é estimativa e o que é simulado

| Tipo | O quê |
|---|---|
| **Modelo treinado** | Casas danificadas pela chuva: XGBoost com 4.706 desastres do Brasil (Atlas + INMET), regra de monotonia, faixa de 10–90% por validação cruzada |
| **Dado real** | Casas por área (CNEFE/IBGE × Decreto 7.072/2025); números de 2024 (683 em abrigos, 2.000 fora de casa, 8.000 famílias, compras do LicitaCon); moradores por domicílio e bebês (Censo 2022); cota de atenção e pico de 2024 do São Gonçalo |
| **Norma** | Quantidades por família (Portaria SDS-PE 2976/2025) |
| **Estimativa da equipe** | reta entre o nível sem casas e o pico de 2024 (as casas não se distribuem por igual em altitude, mas não há altitude casa a casa); chuva → dias (+5 dias a cada 50 mm); 15 dias de atendimento; entrega a cada 15 dias; 6 fraldas por bebê por dia e 30 por pacote; cobertor e travesseiro por pessoa; correspondência nível → área do mapa |
| **Simulado (demonstração)** | O **estoque** da demo: a Defesa Civil não tem estoque cadastrado, e ele foi gerado a partir da própria previsão. Está marcado como simulado |

## 9. Limitações

- **Proporção de 2024 em todos os níveis.** Os números seguem a proporção de 2024: por exemplo, 6,4% das casas mandam alguém ao abrigo. No amarelo (Z3 e Laranjal, áreas mais expostas) e no roxo (dique falhando), a proporção real pode ser outra. Não há dado de abrigo por bairro para calibrar.
- **A reta nível → casas** usa só dois pontos por régua. Com mais eventos medidos (nível do rio × casas alagadas), daria para trocar a reta por uma curva real. A régua do canal também não está no mesmo referencial de altitude do mapa do decreto.
- **A chuva** só muda os dias de atendimento; não há série que ligue a chuva local a casas alagadas em Pelotas.
- **Refeições e água para beber no abrigo** não estão na lista. Em 2024 elas vieram de cozinhas e doações.
- **Leitura da nota.** A leitura de PDF e foto depende da IA e pode errar, e por isso a conferência do gestor é obrigatória.
- **Validação.** A reta nível → casas, a regra da chuva, a duração e a norma usada precisam ser validadas com a Defesa Civil de Pelotas.

---

# Parte 2 – Parte técnica

## 10. Arquitetura

```
 Navegador ── Front S.U.P.R.I. (front/, porta 5173)
                │                         │
                │ previsão                │ estoque, avisos, notas
                ▼                         ▼
 Back de previsão (raiz, 8080)      Back de estoque (estoque-api/, 8081)
 Java 21 + Spring Boot 3.5          Java 21 + Spring Boot 4.2
 lê CSVs de dados/gerados           PostgreSQL (hackapel_db)
                                    Groq (leitura de nota)
```

- **Os dois backs não conversam entre si.** O front junta as informações: pede o plano a um e o saldo ao outro, e cruza no navegador.
- **O cruzamento compara nomes sem acento, espaço e maiúscula.** "Cesta básica", "CESTA BÁSICA" e `cesta_basica` são o mesmo material.
- **Back de previsão:** código em `src/main/java/br/com/hackapel/enchente/` (`PrevisaoPelaAgua`: nível da água → casas e chuva → dias; `PlanoAntecipadoService`: casas → pessoas → listas). As regras e os números ficam em `src/main/resources/application.yml`, com a fonte de cada número em comentário.
- **Back de estoque:** código do colega, em `estoque-api/`. Leitura de nota em `LeitorNotaFiscalService`, avisos em `GestaoEstoqueService`.
- **Front:** regras puras (testáveis) em `front/src/lib/supri/dominio.ts`, chamadas HTTP em `front/src/lib/supri/api.ts`. Se um back não responder, o front usa dados locais de demonstração e mostra um aviso.

## 11. Endpoints

### Previsão (porta 8080)

`POST /api/previsao/antecipada`

```json
{ "tipo": "enchente", "data": "2026-12-15", "avisoInmet": "laranja",
  "nivelSaoGoncaloM": 2.6, "nivelLagoaM": 1.8, "chuvaPrevistaMm": 75 }
```

- `tipo`, `data` e `avisoInmet` são obrigatórios. `avisoInmet` aceita verde, amarelo, laranja, vermelho ou roxo.

Resposta, com os 5 níveis:

```json
{ "municipio": "Pelotas", "tipo": "enchente", "data": "2026-12-15", "avisoInmet": "laranja",
  "nivelSaoGoncaloM": 2.6, "nivelLagoaM": 1.8, "chuvaPrevistaMm": 75.0,
  "nivelMaisProvavel": 3,
  "previsao": { "base": "sao_goncalo", "nivelAguaM": 2.6, "casas": 5563, "casasMin": 5340, "casasMax": 5681,
    "pessoasAtingidas": 13797, "pessoasEmAbrigos": 356, "familias": 4168, "pessoasForaDeCasa": 1042,
    "diasAtendimento": 20, "nivelEquivalente": 3,
    "abrigo": { "baseadoEmEventos": 1, "materiais": [ "..." ] },
    "familiasAtingidas": { "baseadoEmEventos": 0, "materiais": [ "..." ] } },
  "niveis": [
    { "nivel": 3, "cor": "laranja", "nome": "Alerta alto", "cenario": "Abaixo de 4 m, fora do dique (dique segura)",
      "casas": 5861, "pessoasEmAbrigos": 375,
      "abrigo": { "baseadoEmEventos": 1, "materiais": [
        { "categoria": "dormitorio", "material": "colchao", "quantidade": 375, "unidade": "UN", "baseadoEmEventos": 1 } ] },
      "familiasAtingidas": { "baseadoEmEventos": 0, "materiais": [
        { "categoria": "alimentacao", "material": "cesta_basica", "quantidade": 4391, "unidade": "UN", "baseadoEmEventos": 0 } ] } }
  ] }
```

- **`previsao`:** a previsão principal, pelo nível da água e pela chuva. Sem nível de água informado, `base` = `"aviso"` e as casas são as do nível do aviso.
- **`nivelMaisProvavel`:** 1 = verde … 5 = roxo.
- **`baseadoEmEventos`:** 0 quando a quantidade vem de norma ou de necessidade.
- **Outros endpoints**, do plano por cenário do mapa: `GET /api/enchente/cenarios`, `GET /api/enchente/cenarios/{id}` e `GET /api/enchente/camadas` (GeoJSON).
- **O XGBoost** é treinado quando o servidor sobe (cerca de 6 segundos) em `antes/PrevisaoDanos.java` e aparece em `previsao.danos`. A regressão "durante o evento" (`POST /api/previsao`) continua disponível, fora da tela.

### Estoque (porta 8081)

| Método e caminho | O que faz |
|---|---|
| `GET /api/materiais` | lista o estoque, em ordem de cadastro |
| `POST /api/materiais` | cadastra; se o nome já existe, atualiza |
| `PUT /api/materiais/{id}`, `DELETE /api/materiais/{id}` | edita ou remove |
| `PATCH /api/materiais/{id}/movimentar` `{ "deltaQuantidade": -15 }` | entrada (+) ou saída (−) |
| `GET /api/avisos?apenasAbertos=true` | avisos de compra |
| `PATCH /api/avisos/{id}/resolver` | marca como resolvido ("compra feita") |
| `POST /api/avisos/ia-local` `{ material, quantidadeSugerida, faixaMinima, faixaMaxima, mensagem }` | aviso vindo da previsão (botão "Gerar avisos de compra") |
| `POST /api/notas-fiscais/extrair` (multipart, campo `arquivo`) | prévia dos itens da nota; não grava |
| `POST /api/notas-fiscais/confirmar` `{ "itensConfirmados": [...] }` | soma os itens ao estoque e atualiza os avisos |
| `GET/POST /api/eventos`, `PATCH /api/eventos/{id}/encerrar` | registro de eventos climáticos |
| `GET /api/health` | saúde do serviço |

## 12. Configuração

- **Chave do Groq:** fica no `.env` da raiz (`LLM_API_KEY`, `LLM_MODEL`, `LLM_FALLBACK_MODEL`; modelo `.env.example`). O `.env` **nunca** vai para o git. O back de estoque lê o mesmo `.env`, e `LLM_VISION_MODEL` muda o modelo de imagem (padrão: `qwen/qwen3.8-27b`).
- **Banco do estoque:**
  - URL padrão: `jdbc:postgresql://localhost:5432/hackapel_db`, usuário `postgres`.
  - Para mudar: `ESTOQUE_DB_URL`, `ESTOQUE_DB_USER` e `ESTOQUE_DB_PASSWORD`. As tabelas são criadas sozinhas.
  - Neste computador o PostgreSQL aceita conexões locais sem senha.
- **CORS:** o back de previsão libera só o front (`cors.origens` no `application.yml`), e o back de estoque libera qualquer origem.
- **Endereços no front:** `VITE_API_URL` (padrão `http://localhost:8080/api`) e `VITE_ESTOQUE_URL` (padrão `http://localhost:8081/api`).

## 13. Como rodar

Cada um num PowerShell, na pasta do projeto:

```powershell
# 1. Previsão (porta 8080)
.\mvnw.cmd spring-boot:run

# 2. Estoque (porta 8081). Precisa do PostgreSQL rodando, com o banco hackapel_db criado.
cd estoque-api; .\mvnw.cmd spring-boot:run

# 3. Front (porta 5173). Na primeira vez: npm install
cd front; npm run dev
```

Abrir http://localhost:5173.

Para a demonstração, o estoque simulado é carregado com os dois backs no ar:

```powershell
python scripts/popular_estoque_demo.py
```

Teste rápido da previsão, sem o front:

```powershell
$b = @{tipo="enchente"; data="2026-12-15"; avisoInmet="laranja"; nivelSaoGoncaloM=3.1} | ConvertTo-Json
$r = Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/previsao/antecipada -ContentType "application/json" -Body $b
$r.previsao | Select-Object base, casas, casasMin, casasMax, pessoasEmAbrigos, diasAtendimento
$r.nivelMaisProvavel                                # 4: a água (3,10 m) subiu do laranja para o vermelho
$r.previsao.familiasAtingidas.materiais | Format-Table material, quantidade, unidade
```

## 14. Testes

| Parte | Comando | Testes |
|---|---|---:|
| Previsão | `.\mvnw.cmd test` (com o servidor da 8080 desligado) | 105 |
| Estoque | `cd estoque-api; .\mvnw.cmd test` (com o PostgreSQL no ar e o servidor da 8081 desligado) | 13 |
| Front | `cd front; npx vitest run` | 15 |
| Scripts Python (geometria do mapa) | `python -m unittest discover -s scripts -p "test_*.py"` | 5 |

## 15. Dados e scripts

- **Dados brutos** (fora do git) ficam em `dados/`.
- **Dados gerados** ficam em `dados/gerados/` e saem dos scripts em `scripts/` (Python, só biblioteca padrão).
- **Os scripts mais importantes para este fluxo:**
  - `scripts/gerar_enchente.py`: casas por área do mapa de cotas. Confere os números da apresentação oficial e para se algum não bater.
  - `scripts/calcular_taxas_enchente.py`: medianas das compras de prefeituras do RS em enchentes. Hoje servem só de conferência; nenhum item usa.
  - `scripts/popular_estoque_demo.py`: o estoque simulado.
- **A lista completa** está no `CLAUDE.md`. Pendências e limitações em detalhe ficam em `docs/pendencias.md`.

## 16. Próximos passos

- Validar com a Defesa Civil de Pelotas a reta nível → casas, a regra da chuva, a duração de 15 dias e a norma de quantidades.
- Melhorar o XGBoost com dados de nível do rio por evento (hoje ele não vê o rio) e reduzir a faixa.
- Trocar o estoque simulado pelo estoque real, quando houver.
- Avaliar a inclusão de refeições e água potável no abrigo.
