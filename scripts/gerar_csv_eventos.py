"""
Converte a planilha do Atlas Digital de Desastres (xlsx, 84 MB) em dois CSVs pequenos
que o sistema Java lê ao subir:

  dados/eventos_brasil_com_danos.csv  -> eventos usados no treino do modelo
  dados/populacao_municipios.csv      -> população (Censo 2022) por código IBGE

Por que um script separado, e não ler o xlsx direto no Java?
  - O xlsx tem ~260 MB de XML por aba. Ler isso toda vez que a aplicação sobe
    demoraria cerca de 1 minuto. O CSV filtrado é lido em menos de 1 segundo.
  - O recorte (quais tipos de desastre, só eventos com casas atingidas) fica
    documentado aqui, num lugar só, e pode ser refeito a qualquer momento.

Usa só a biblioteca padrão do Python (não precisa instalar pandas/openpyxl).
Um arquivo .xlsx é um .zip com arquivos XML dentro; lemos o XML em "streaming"
(iterparse) para não carregar 260 MB na memória de uma vez.

Como rodar (na raiz do projeto):
  python scripts/gerar_csv_eventos.py dados/BD_Atlas_1991_2025_com_populacao.xlsx
"""

import csv
import sys
import unicodedata
import zipfile
import xml.etree.ElementTree as ET
from collections import Counter
from datetime import date, timedelta
from pathlib import Path

# Namespace do XML do Excel: toda tag vem prefixada com ele.
NS = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
NS_REL = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id"

# Aba usada: valores em R$ corrigidos para dez/2024 (IGP-DI), para que valores de
# anos diferentes possam ser comparados.
ABA = "Atlas Valores Corrigidos"

# Tipos de desastre que entram no modelo. A chave é a "descricao_tipologia" do Atlas
# (sem acento, minúscula); o valor é o nome curto usado no sistema.
# "Vendavais e Ciclones" engloba vários códigos COBRADE (13215, 13112, 13212, 13111);
# filtrar pela descrição pega todos eles, como no recorte original de 15.682 eventos.
TIPOS = {
    "enxurradas": "enxurrada",
    "chuvas intensas": "chuva_intensa",
    "inundacoes": "inundacao",
    "vendavais e ciclones": "vendaval",
    "granizo": "granizo",
    "alagamentos": "alagamento",
    "tornado": "tornado",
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


def sem_acento(texto: str) -> str:
    """Remove acentos e passa para minúsculas, para comparar textos com segurança."""
    normalizado = unicodedata.normalize("NFKD", texto)
    return "".join(c for c in normalizado if not unicodedata.combining(c)).strip().lower()


def letra_da_coluna(referencia: str) -> str:
    """'AB12' -> 'AB'. No XML cada célula diz sua posição; ficamos só com a coluna."""
    return "".join(c for c in referencia if c.isalpha())


def data_excel(serial: str) -> str:
    """O Excel guarda datas como número de dias desde 30/12/1899. Converte para AAAA-MM-DD."""
    return (date(1899, 12, 30) + timedelta(days=int(float(serial)))).isoformat()


def inteiro(valor: str) -> int:
    """Converte número da planilha ('3', '3.0' ou vazio) para inteiro; vazio vira 0."""
    if valor is None or valor.strip() == "":
        return 0
    return int(round(float(valor)))


def caminho_da_aba(arquivo_zip: zipfile.ZipFile, nome_aba: str) -> str:
    """Descobre qual XML interno (xl/worksheets/sheetN.xml) corresponde à aba pelo nome."""
    workbook = ET.fromstring(arquivo_zip.read("xl/workbook.xml"))
    relacoes = ET.fromstring(arquivo_zip.read("xl/_rels/workbook.xml.rels"))
    destino_por_id = {r.get("Id"): r.get("Target") for r in relacoes}
    for aba in workbook.iter(NS + "sheet"):
        if aba.get("name") == nome_aba:
            destino = destino_por_id[aba.get(NS_REL)].lstrip("/")
            return destino if destino.startswith("xl/") else "xl/" + destino
    raise SystemExit(f"Aba '{nome_aba}' não encontrada na planilha.")


def textos_compartilhados(arquivo_zip: zipfile.ZipFile) -> list:
    """Alguns xlsx guardam os textos numa tabela separada (sharedStrings); outros, dentro da célula."""
    if "xl/sharedStrings.xml" not in arquivo_zip.namelist():
        return []
    textos = []
    with arquivo_zip.open("xl/sharedStrings.xml") as f:
        for _, el in ET.iterparse(f):
            if el.tag == NS + "si":
                textos.append("".join(t.text or "" for t in el.iter(NS + "t")))
                el.clear()
    return textos


def linhas_da_aba(caminho_xlsx: str, nome_aba: str):
    """Gera cada linha da aba como dicionário {nome_da_coluna: valor_texto}."""
    with zipfile.ZipFile(caminho_xlsx) as z:
        compartilhados = textos_compartilhados(z)
        cabecalho = None  # letra da coluna -> nome do cabeçalho
        with z.open(caminho_da_aba(z, nome_aba)) as f:
            for _, el in ET.iterparse(f):
                if el.tag != NS + "row":
                    continue
                valores = {}
                for celula in el.iter(NS + "c"):
                    v = celula.find(NS + "v")
                    if v is not None:
                        texto = v.text or ""
                        if celula.get("t") == "s":  # índice na tabela de textos compartilhados
                            texto = compartilhados[int(texto)]
                    else:  # texto "inline", guardado dentro da própria célula
                        texto = "".join(t.text or "" for t in celula.iter(NS + "t"))
                    valores[letra_da_coluna(celula.get("r"))] = texto
                el.clear()  # libera a memória da linha já lida
                if cabecalho is None:
                    cabecalho = valores
                    continue
                yield {nome: valores.get(letra, "") for letra, nome in cabecalho.items()}


def main():
    if len(sys.argv) != 2:
        raise SystemExit("Uso: python scripts/gerar_csv_eventos.py dados/<planilha_do_atlas>.xlsx")
    caminho_xlsx = sys.argv[1]
    pasta_dados = Path(caminho_xlsx).parent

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

    saida_eventos = pasta_dados / "eventos_brasil_com_danos.csv"
    with open(saida_eventos, "w", newline="", encoding="utf-8") as f:
        escritor = csv.writer(f)
        escritor.writerow(CABECALHO_EVENTOS)
        escritor.writerows(eventos)

    saida_pop = pasta_dados / "populacao_municipios.csv"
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
