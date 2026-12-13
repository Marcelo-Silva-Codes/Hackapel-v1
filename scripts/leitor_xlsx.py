"""
Funções comuns aos scripts: leitura de xlsx em "streaming" e normalização de texto.

Um arquivo .xlsx é um .zip com arquivos XML dentro. Em vez de instalar pandas/openpyxl,
lemos o XML aos pedaços (iterparse), linha por linha, sem carregar a planilha inteira na
memória. Assim funciona com planilhas de centenas de MB usando só a biblioteca padrão.
"""

import unicodedata
import zipfile
import xml.etree.ElementTree as ET

# Namespace do XML do Excel: toda tag vem prefixada com ele.
NS = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
NS_REL = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id"


def sem_acento(texto: str) -> str:
    """Remove acentos, tira espaços das pontas e passa para MAIÚSCULAS ("Domicílio" -> "DOMICILIO")."""
    if texto is None:
        return ""
    normalizado = unicodedata.normalize("NFKD", texto)
    return "".join(c for c in normalizado if not unicodedata.combining(c)).strip().upper()


def letra_da_coluna(referencia: str) -> str:
    """'AB12' -> 'AB'. No XML cada célula diz sua posição; ficamos só com a coluna."""
    return "".join(c for c in referencia if c.isalpha())


def abas(caminho_xlsx: str) -> dict:
    """Nome de cada aba -> caminho do XML interno dela (xl/worksheets/sheetN.xml)."""
    with zipfile.ZipFile(caminho_xlsx) as z:
        workbook = ET.fromstring(z.read("xl/workbook.xml"))
        relacoes = ET.fromstring(z.read("xl/_rels/workbook.xml.rels"))
    destino_por_id = {r.get("Id"): r.get("Target") for r in relacoes}
    resultado = {}
    for aba in workbook.iter(NS + "sheet"):
        destino = destino_por_id[aba.get(NS_REL)].lstrip("/")
        resultado[aba.get("name")] = destino if destino.startswith("xl/") else "xl/" + destino
    return resultado


def _textos_compartilhados(z: zipfile.ZipFile) -> list:
    """Alguns xlsx guardam os textos numa tabela separada (sharedStrings); outros, dentro da célula."""
    if "xl/sharedStrings.xml" not in z.namelist():
        return []
    textos = []
    with z.open("xl/sharedStrings.xml") as f:
        for _, el in ET.iterparse(f):
            if el.tag == NS + "si":
                textos.append("".join(t.text or "" for t in el.iter(NS + "t")))
                el.clear()
    return textos


def linhas_da_aba(caminho_xlsx: str, nome_aba: str):
    """Gera cada linha da aba como dicionário {nome_do_cabeçalho: valor_texto}."""
    caminho_interno = abas(caminho_xlsx).get(nome_aba)
    if caminho_interno is None:
        raise SystemExit(f"Aba '{nome_aba}' não encontrada em {caminho_xlsx}.")
    with zipfile.ZipFile(caminho_xlsx) as z:
        compartilhados = _textos_compartilhados(z)
        cabecalho = None  # letra da coluna -> nome do cabeçalho
        with z.open(caminho_interno) as f:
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


def cabecalho_da_aba(caminho_xlsx: str, nome_aba: str) -> list:
    """Só os nomes das colunas (lê até a primeira linha de dados e para)."""
    for linha in linhas_da_aba(caminho_xlsx, nome_aba):
        return list(linha.keys())
    return []
