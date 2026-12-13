"""
Converte a planilha do Atlas Digital de Desastres (xlsx, 84 MB) em dois CSVs pequenos
que o sistema Java lê ao subir:

  dados/gerados/eventos_brasil_com_danos.csv  -> eventos usados no treino do modelo
  dados/gerados/populacao_municipios.csv      -> população (Censo 2022) por código IBGE

Por que um script separado, e não ler o xlsx direto no Java?
  - O xlsx tem ~260 MB de XML por aba. Ler isso toda vez que a aplicação sobe
    demoraria cerca de 1 minuto. O CSV filtrado é lido em menos de 1 segundo.
  - O recorte (quais tipos de desastre, só eventos com casas atingidas) fica
    documentado aqui, num lugar só, e pode ser refeito a qualquer momento.

Usa só a biblioteca padrão do Python (não precisa instalar pandas/openpyxl).

Como rodar (na raiz do projeto):
  python scripts/gerar_csv_eventos.py
  python scripts/gerar_csv_eventos.py <planilha.xlsx> <pasta_de_saida>   (opcional)
"""

import csv
import sys
from collections import Counter
from datetime import date, timedelta
from pathlib import Path

# Permite importar o módulo vizinho mesmo rodando de outra pasta.
sys.path.insert(0, str(Path(__file__).resolve().parent))
from leitor_xlsx import linhas_da_aba, sem_acento  # noqa: E402

PLANILHA_PADRAO = "dados/atlas/BD_Atlas_1991_2025_com_populacao.xlsx"
SAIDA_PADRAO = "dados/gerados"

# Aba usada: valores em R$ corrigidos para dez/2024 (IGP-DI), para que valores de
# anos diferentes possam ser comparados.
ABA = "Atlas Valores Corrigidos"

# Tipos de desastre que entram no modelo. A chave é a "descricao_tipologia" do Atlas
# (sem acento, maiúscula); o valor é o nome curto usado no sistema.
# "Vendavais e Ciclones" engloba vários códigos COBRADE (13215, 13112, 13212, 13111);
# filtrar pela descrição pega todos eles, como no recorte original de 15.682 eventos.
TIPOS = {
    "ENXURRADAS": "enxurrada",
    "CHUVAS INTENSAS": "chuva_intensa",
    "INUNDACOES": "inundacao",
    "VENDAVAIS E CICLONES": "vendaval",
    "GRANIZO": "granizo",
    "ALAGAMENTOS": "alagamento",
    "TORNADO": "tornado",
}

# Colunas do Atlas que usamos (nome do cabeçalho na planilha).
COL_MUNICIPIO = "Nome_Municipio"
COL_UF = "Sigla_UF"
COL_REGIAO = "regiao"
COL_DATA = "Data_Evento"
COL_TIPOLOGIA = "descricao_tipologia"
COL_IBGE = "Cod_IBGE_Mun"
COL_POPULACAO = "Populacao_Censo2022"
COL_STATUS = "Status"
COL_DESABRIGADOS = "DH_DESABRIGADOS"
COL_DESALOJADOS = "DH_DESALOJADOS"
COL_DANIFICADAS = "DM_Uni Habita Danificadas"
COL_DESTRUIDAS = "DM_Uni Habita Destruidas"
COL_VALOR_HAB = "DM_Uni Habita Valor"

CABECALHO_EVENTOS = [
    "data", "municipio", "uf", "regiao", "cod_ibge", "tipo", "status",
    "desalojados", "desabrigados", "casas_danificadas", "casas_destruidas",
    "valor_habitacao_rs_dez2024",
]


def data_excel(serial: str) -> str:
    """O Excel guarda datas como número de dias desde 30/12/1899. Converte para AAAA-MM-DD."""
    return (date(1899, 12, 30) + timedelta(days=int(float(serial)))).isoformat()


def inteiro(valor: str) -> int:
    """Converte número da planilha ('3', '3.0' ou vazio) para inteiro; vazio vira 0."""
    if valor is None or valor.strip() == "":
        return 0
    return int(round(float(valor)))


def main():
    caminho_xlsx = sys.argv[1] if len(sys.argv) > 1 else PLANILHA_PADRAO
    pasta_saida = Path(sys.argv[2] if len(sys.argv) > 2 else SAIDA_PADRAO)
    pasta_saida.mkdir(parents=True, exist_ok=True)

    eventos = []
    populacao = {}           # cod_ibge -> população
    populacao_conflito = 0   # quantas vezes o mesmo município veio com população diferente

    for linha in linhas_da_aba(caminho_xlsx, ABA):
        cod_ibge = linha[COL_IBGE].strip()

        # População: guardamos de TODOS os municípios do Atlas (não só dos eventos filtrados),
        # para que a previsão funcione para qualquer município informado.
        if cod_ibge and linha[COL_POPULACAO].strip():
            pop = inteiro(linha[COL_POPULACAO])
            if cod_ibge in populacao and populacao[cod_ibge] != pop:
                populacao_conflito += 1
            populacao.setdefault(cod_ibge, pop)

        # Filtro 1: só os tipos de desastre que interessam (chuva, vento, água).
        tipo = TIPOS.get(sem_acento(linha[COL_TIPOLOGIA]))
        if tipo is None:
            continue

        # Filtro 2: só eventos com casas atingidas. Sem isso não há o que prever
        # (e muitos municípios simplesmente não preenchem os danos).
        danificadas = inteiro(linha[COL_DANIFICADAS])
        destruidas = inteiro(linha[COL_DESTRUIDAS])
        if danificadas + destruidas <= 0:
            continue

        eventos.append([
            data_excel(linha[COL_DATA]),
            linha[COL_MUNICIPIO].strip(),
            linha[COL_UF].strip(),
            linha[COL_REGIAO].strip(),
            cod_ibge,
            tipo,
            linha[COL_STATUS].strip(),
            inteiro(linha[COL_DESALOJADOS]),
            inteiro(linha[COL_DESABRIGADOS]),
            danificadas,
            destruidas,
            f"{float(linha[COL_VALOR_HAB] or 0):.2f}",
        ])

    # Ordena por data para o arquivo ficar fácil de ler e o resultado ser sempre igual.
    eventos.sort(key=lambda e: (e[0], e[4], e[5]))

    saida_eventos = pasta_saida / "eventos_brasil_com_danos.csv"
    with open(saida_eventos, "w", newline="", encoding="utf-8") as f:
        escritor = csv.writer(f)
        escritor.writerow(CABECALHO_EVENTOS)
        escritor.writerows(eventos)

    saida_pop = pasta_saida / "populacao_municipios.csv"
    with open(saida_pop, "w", newline="", encoding="utf-8") as f:
        escritor = csv.writer(f)
        escritor.writerow(["cod_ibge", "populacao"])
        for cod in sorted(populacao):
            escritor.writerow([cod, populacao[cod]])

    # Resumo para conferência (o recorte esperado tem 15.682 eventos).
    print(f"Eventos gravados: {len(eventos)} -> {saida_eventos}")
    print("Por região:", dict(Counter(e[3] for e in eventos).most_common()))
    print("Por tipo:", dict(Counter(e[5] for e in eventos).most_common()))
    print(f"Municípios com população: {len(populacao)} -> {saida_pop}")
    if populacao_conflito:
        print(f"ATENÇÃO: {populacao_conflito} linhas com população diferente para o mesmo município.")
    sem_pop = sum(1 for e in eventos if e[4] not in populacao)
    print(f"Eventos sem população: {sem_pop}")


if __name__ == "__main__":
    main()
