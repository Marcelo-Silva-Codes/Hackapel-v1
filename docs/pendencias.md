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

## Mocks

Nenhum até agora.
