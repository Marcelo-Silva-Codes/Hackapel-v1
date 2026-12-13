# Pendências

Tudo o que ainda é estimativa, mock ou dado faltante fica registrado aqui.

## Dados

- **Taxas de material por casa** (`TaxasCompras.java`): vêm de compras reais. São a mediana por tipo de evento em `eventos_x_compras.csv`; entram eventos com pelo menos 20 casas e 10 unidades do material, e um tipo com menos de 10 eventos usa a taxa geral.
  - Telhas: geral 5,8 (100 eventos); vendaval 4,2; granizo 11,0; chuva intensa 2,4.
  - **Lonas estão SUBESTIMADAS**: 0,10 por casa (32 eventos). Muitas compras de lona foram em metro (M), m² (M2) ou jogo (JG), unidades que não entram na conta, que só soma UN, RL e PC. É preciso converter essas unidades ou confirmar com a Defesa Civil.
  - Ainda são poucos eventos por tipo: confirmar os valores com a Defesa Civil.
- **Valor das compras:** o valor homologado vem preenchido em só ~2% dos itens antes de 2024 (~20% em 2024–2025). O `eventos_x_compras.csv` traz também o valor **estimado**, preenchido em mais de 97% dos itens.
- **Compras sem evento:** 1.801 das 2.417 compras de prefeituras não têm evento do Atlas, com casas atingidas, nos 90 dias anteriores. Pode ser emergência sem registro de casas no Atlas, compra fora da janela ou emergência de outro tipo.
- **Lacunas nos arquivos brutos:**
  - LicitaCon sem 2015, 2019 e 2026; os arquivos de 2015 e 2026 vieram vazios e foram apagados;
  - INMET sem 2016 e 2023;
  - INMET 2026 vai só até 30/11;
  - LicitaCon 2013 e 2014 quase sem licitações (137 e 250).
- **Não vieram:** CPDC (Portal da Transparência), empenhos de Pelotas (XML) e empenhos de Porto Alegre (CSV). Quando chegarem, vão para `dados/outros/`.
- **INMET em UTC:** o dia de `inmet_diario.csv` é o dia UTC do arquivo (3 h à frente de Brasília). Para ligar a chuva a um evento, considerar o dia anterior e o seguinte.

## Plano de enchente (Pelotas)

- **Escala proporcional:** pessoas e materiais dos cenários ≠ 2024 supõem que as necessidades crescem na proporção das casas atingidas. O TAMANHO de cada nível vem do mapa (amarelo 2.480 casas, roxo 38.166), mas a PROPORÇÃO é a de 2024 em todos: 6,4% das casas com gente no abrigo (683 ÷ 10.680), 75% viram família atendida (8.000), 19% com gente fora de casa (2.000). No amarelo (Z3, Laranjal, áreas mais expostas) e no roxo (dique falhando) a proporção real pode ser outra; não há dado de abrigo por bairro ou cota para calibrar.
- **Lanche:** a licitação 4123 (28/05/2024) tem **2 itens** de 21.000 unidades (1.400 por dia, 15 dias): pão com maionese e patê, e pão com margarina e mortadela. A configuração usa 1.400/dia, como informado pela equipe. Se os dois itens foram servidos juntos, o real é 2.800/dia. Confirmar com a Prefeitura.
- **Unidades corrigidas pelo LicitaCon:** esponja = 2.000 **PAC** (pacotes); água sanitária = 1.000 **GAL** (2 L).
- **Compras de 2024 que não entraram na lista de materiais:** desinfetante (1.000 GAL); 2.996 kits de limpeza (31/07); talheres descartáveis (10.000 garfos, 10.000 facas, 6.000 pacotes de colheres); banheiros químicos (4 + 2 + 2); luvas de procedimento (1.200 CX); lâmpadas (100); tenda por 30 dias. Decidir com a equipe se entram.
- **Fora das cotas:** 1.480 das 10.680 casas alagadas em 2024 ficam fora das áreas baixas do decreto (aparecem como `semCota` em igual_2024).
- **Fora das microrregiões:** 11.667 domicílios (zona rural, Colônia Z3, parte do Laranjal) não caem em nenhuma das 107 microrregiões urbanas; aparecem como "Fora das microrregiões urbanas" e não servem de referência para os abrigos.
- **"VAZIO URBANO":** 13 microrregiões têm esse nome. Para não serem somadas como uma só, ganham o código e a macrorregião no nome (ex.: "VAZIO URBANO (FR.3.1, FRAGATA)").
- **Escolas estaduais abaixo de 4 m:** 10 (sem número oficial para conferir).
- **Abrigos:** a escolha considera só a localização (fora da área abaixo de 4 m e perto das microrregiões mais atingidas). Faltam capacidade, cozinha, banheiros e acessibilidade de cada escola.

## Lista antecipada por nível (`POST /api/previsao/antecipada`)

- **Duas bases diferentes:**
  - `abrigo` vem do que Pelotas comprou para os abrigos em 2024 (ex.: 0,016 colchão por casa);
  - `familiasAtingidas` vem da necessidade por família (Portaria SDS-PE 2976/2025) e, no que ela não cobre, do que prefeituras do RS compraram.
- **Quem recebe na lista das famílias:** as famílias atingidas, 8.000 em 2024 (Auxílio Reconstrução), proporcionais às casas do nível. Antes eram todas as casas da mancha × taxa por casa do RS, o que inflava a lista: a taxa do RS foi medida por casa **danificada/destruída** do Atlas e era aplicada a **todos** os domicílios da área alagada (no vermelho davam ~33 mil cestas; agora são 8.000).
- **Norma de Pernambuco:** não achamos norma federal com quantidades de ajuda humanitária; usamos a Portaria GAB/SDS nº 2976/2025 (PE, art. 3º): 1 cesta e 1 kit de higiene e 20 L de água para cada fração de até 4 pessoas da família, 1 kit de limpeza por residência, 2 lençóis por pessoa desalojada/desabrigada. Confirmar com a Defesa Civil de Pelotas se ela segue outra norma (do RS ou própria).
- **Média de moradores:** 2,48 por domicílio (IBGE, Censo 2022, Pelotas) dá 1 fração de até 4 pessoas por família. Famílias maiores que 4 pessoas recebem 2 cestas na prática; a média não enxerga isso, então a lista pode ficar um pouco abaixo.
- **Duração:** 15 dias fixos (`enchente.familias.dias`), como o contrato de lanches de 2024, com nova entrega de cesta, kit de higiene e água a cada 15 dias (decisão da equipe). Não é campo da entrada, para não mudar o contrato combinado com o front. Em 2024 a água ficou alta por mais de um mês: confirmar a duração com a Defesa Civil.
- **Água em litros:** o script converte as compras de água para litros lendo o volume na descrição (500 ml, 5 L, 20 L, fardo com 12). 28 itens sem volume ou que não eram água (vasilhame, refeição, transporte) ficaram fora. Mesmo assim a taxa do RS é muito dispersa (P25 0,03 L e P75 59 L por casa, 5 eventos), por isso a água das famílias usa a portaria, e não o RS.
- **Faixa P25–P75:** o `taxas_enchente.csv` tem as colunas `p25` e `p75` (o meio das compras reais), mas elas **não aparecem na resposta**, para não mudar o contrato. Servem de conferência.
- **Cobertor e travesseiro:** 1 por pessoa fora de casa, a mesma base do lençol (decisão da equipe). Antes usavam a mediana do RS × famílias e davam 6.204 cobertores e 9.690 travesseiros no vermelho, contra 2.000 pessoas fora de casa.
- **Fralda pela necessidade:** bebês = pessoas atingidas × 3,04% (crianças de 0 a 2 anos em Pelotas: 9.907 de 325.685, IBGE/SIDRA 9514, Censo 2022) × **6 fraldas por dia** × 15 dias, em **pacotes de 30**. Os números 6 por dia e 30 por pacote são **estimativas da equipe**, a confirmar com a Assistência Social. Vermelho: 604 bebês, 1.812 pacotes (antes, 4.034 pela mediana do RS).
- **Mediana do RS (`taxa-rs`) não é mais usada** em nenhum item: ela não olhava quantas pessoas ou bebês havia. O mecanismo e o `taxas_enchente.csv` continuam como opção e conferência.
- **Previsão pelo nível da água (reta PROVISÓRIA):** casas = 10.680 × (nível − nível sem casas) ÷ (pico de 2024 − nível sem casas). Pontos: São Gonçalo 2,10 m (atenção, Prefeitura) e 3,04/3,06/3,10 m (pico de 2024: Prefeitura, CNN, outras notícias); Lagoa 1,70 m e 2,88 m (CNN). Hipótese: casas distribuídas por igual entre os dois pontos (não temos altitude casa a casa). A régua do canal não está no mesmo referencial (datum) das cotas do terreno do decreto. Validar com a Defesa Civil; com mais eventos medidos, trocar a reta por uma curva real.
- **Chuva → dias (PROVISÓRIO):** até 50 mm, 15 dias; cada 50 mm a mais, +5 dias. Estimativa da equipe: não há série que ligue chuva local à duração do atendimento.
- **Modelo treinado (XGBoost) na tela, com limites:** prevê casas danificadas pela chuva (Atlas: dano, não exposição). Sem a regra de monotonia previa menos casas com mais chuva; com ela, ficou coerente. A faixa de 10–90% é larga (ex.: 12 a 965 casas com 100 mm): o modelo explica pouco (R² baixo na validação). Não vê o nível do rio. O gestor não informa vento: usa a rajada típica (mediana) das inundações do Sul; a chuva do dia é estimada como um terço dos 3 dias.
- **Colchão e lanche no abrigo = necessidade, não compra:** 1 colchão por pessoa no abrigo e 2 lanches por pessoa por dia × 15 dias (o lanche sai como total do período). Em 2024 a Prefeitura comprou só 170 colchões para 683 pessoas; o resto veio de doações e do Estado. O `/api/enchente/cenarios/{id}` continua mostrando a compra real (170).
- **Níveis → cenários:** amarelo = 0–2 m fora do dique; laranja = abaixo de 4 m fora do dique; vermelho = igual a 2024; roxo = abaixo de 4 m com o dique falhando. A correspondência foi definida pela equipe e precisa ser validada com a Defesa Civil.
- **Materiais excluídos:** telha, madeira, prego e lona não são materiais de enchente (decisão da equipe).

## Mocks

- **Estoque simulado** (`scripts/popular_estoque_demo.py`, marcado `MOCK`): a Defesa Civil de Pelotas não tem estoque cadastrado, então, por decisão do Lucas (13/12/2026), o estoque da demonstração é gerado a partir da própria previsão: mínimo = necessário no amarelo; abrigo = 120% do laranja (coberto); famílias = 50% do laranja (com falta); fralda e kit de higiene abaixo do mínimo (para mostrar o aviso de estoque baixo). **Não é dado real**: trocar pelo estoque real quando existir.

## Estoque e nota fiscal (back do colega, `estoque-api/`)

- **Nota fiscal sem chave do Gemini:** a extração devolve a prévia vazia e o gestor preenche os itens à mão antes de confirmar.
- **Nota fiscal com chave:** o arquivo é lido como texto. Funciona para NF-e em XML; PDF e foto não são lidos (os bytes iriam como texto para a IA).
- **Sugestão do aviso de estoque baixo:** 2 × mínimo − saldo (regra do back de estoque, não usa a previsão). As sugestões ligadas à previsão vêm do botão "Gerar avisos de compra" no plano.
