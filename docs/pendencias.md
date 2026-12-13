# Pendências

Tudo o que ainda é estimativa, mock ou dado faltante fica registrado aqui.

## Dados

- **Taxas de material por casa** (`previsao.taxa.*` em `application.properties`): o sistema ainda usa **estimativas** (telhas = 40, lonas = 2 por casa).
  - As compras reais do LicitaCon dão uma mediana de **5,8 telhas por casa**: 100 eventos do RS de 2016 a 2025, cada um com pelo menos 20 casas e 10 telhas.
  - Por tipo: vendaval 4,2; granizo 11,0; chuva intensa 2,4 (gerado por `scripts/cruzar_eventos_compras.py`).
  - Falta decidir com a equipe e a Defesa Civil como usar esse número no sistema.
- **Valor das compras:** o valor homologado vem preenchido em só ~2% dos itens antes de 2024 (~20% em 2024–2025). O `eventos_x_compras.csv` traz também o valor **estimado**, preenchido em mais de 97% dos itens.
- **Compras sem evento:** 1.801 das 2.417 compras de prefeituras não têm evento do Atlas, com casas atingidas, nos 90 dias anteriores. Pode ser emergência sem registro de casas no Atlas, compra fora da janela ou emergência de outro tipo.
- **Lacunas nos arquivos brutos:**
  - LicitaCon sem 2015, 2019 e 2026; os arquivos de 2015 e 2026 vieram vazios e foram apagados;
  - INMET sem 2016 e 2023;
  - INMET 2026 vai só até 30/11;
  - LicitaCon 2013 e 2014 quase sem licitações (137 e 250).
- **Não vieram:** CPDC (Portal da Transparência), empenhos de Pelotas (XML) e empenhos de Porto Alegre (CSV). Quando chegarem, vão para `dados/outros/`.
- **INMET em UTC:** o dia de `inmet_diario.csv` é o dia UTC do arquivo (3 h à frente de Brasília). Para ligar a chuva a um evento, considerar o dia anterior e o seguinte.

## Mocks

Nenhum até agora.
