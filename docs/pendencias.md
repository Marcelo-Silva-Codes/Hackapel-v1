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

- **Escala proporcional:** pessoas e materiais dos cenários ≠ 2024 supõem que as necessidades crescem na proporção das casas atingidas. É uma estimativa, marcada assim na resposta.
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
  - `familiasAtingidas` vem do que prefeituras do RS distribuíram às famílias (ex.: 1 colchão por casa, para repor perdas).
  - Por isso ficam em listas separadas. Os números do RS são grandes (ex.: 3,1 cestas básicas por casa) porque incluem entregas repetidas ao longo de semanas.
- **As taxas do RS são por casa atingida, não por família ou pessoa:** o Atlas só registra casas.
- **Poucos eventos:** água mineral e lençol (5 eventos cada). A caixa d'água (2 eventos) ficou fora, pelo mínimo de 5.
- **Fralda:** contada em **pacotes** (PAC), por decisão da equipe: 0,50 pacote por casa, com base em 5 eventos. As compras em unidades avulsas (UN, 12 eventos) não entram na conta, para não misturar unidades.
- **Colchão e lanche no abrigo = necessidade, não compra:** 1 colchão e 2 lanches por dia por pessoa no abrigo. Em 2024 a Prefeitura comprou só 170 colchões para 683 pessoas; o resto veio de doações e do Estado. O `/api/enchente/cenarios/{id}` continua mostrando a compra real (170).
- **Níveis → cenários:** amarelo = 0–2 m fora do dique; laranja = abaixo de 4 m fora do dique; vermelho = igual a 2024; roxo = abaixo de 4 m com o dique falhando. A correspondência foi definida pela equipe e precisa ser validada com a Defesa Civil.
- **Materiais excluídos:** telha, madeira, prego e lona não são materiais de enchente (decisão da equipe).

## Mocks

Nenhum até agora.
