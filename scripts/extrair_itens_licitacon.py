"""
Extrai do LicitaCon (TCE-RS) os itens de COMPRAS EMERGENCIAIS de materiais de reconstrução
(telha, lona, madeira, prego), lendo os ZIPs anuais direto, sem descompactar.

Entrada:  dados/licitacon/licitacon_AAAA.zip  (cada um com licitacao.csv, item.csv e outros)
Saída:    dados/gerados/itens_licitacon.csv

Passo a passo, para cada ano:
  1. licitacao.csv: guarda só as licitações emergenciais, pela fundamentação legal:
       - "A75VIII"  -> Lei 14.133/2021, art. 75, VIII (dispensa por emergência ou calamidade);
       - "1221..."  -> Medida Provisória 1.221/2024 (calamidade no RS, enchente de 2024);
       - "A24IV"    -> Lei 8.666/1993, art. 24, IV (a regra de emergência antiga).
  2. item.csv: junta cada item à sua licitação pela chave
     (CD_ORGAO, NR_LICITACAO, ANO_LICITACAO, CD_TIPO_MODALIDADE).
  3. Fica com os itens cuja descrição tem uma PALAVRA que COMEÇA com TELHA, LONA,
     MADEIRA/TABUA/CAIBRO/VIGA/RIPA ou PREGO.

Por que "começa com" e não "contém"? Buscar o trecho em qualquer lugar pegava remédios e
palavras sem relação: CLONAZEPAM e PREDNISOLONA (LONA), ESCALONAMENTO (LONA), EMPREGO (PREGO),
MAMADEIRA (MADEIRA), DESENGRIPANTE (RIPA). Com "começa com", esses somem e os números batem
exatamente com o cálculo anterior da equipe (2021: 491 itens; 2023: 1.093; 2024: 3.354).
Ainda entram palavras como TELHADO e LONAS; os serviços (ex.: conserto de telhado) são tirados
depois, em cruzar_eventos_compras.py. O script mostra as palavras pegas, para conferir.

Os CSVs do LicitaCon são UTF-8 com BOM ("utf-8-sig"), separados por vírgula, com ponto decimal.
Ler o ZIP em streaming também confere o CRC de cada arquivo: se algum estiver corrompido,
o Python acusa erro na leitura.

Como rodar (na raiz do projeto; leva alguns minutos por ano):
  python scripts/extrair_itens_licitacon.py
"""

import csv
import io
import re
import sys
import time
import zipfile
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from leitor_xlsx import sem_acento  # noqa: E402

PASTA = Path("dados/licitacon")
SAIDA = Path("dados/gerados/itens_licitacon.csv")

# Material -> trechos procurados na descrição do item (já sem acento e em maiúsculas).
# A ordem importa: o primeiro que bater define o material.
MATERIAIS = [
    ("telha", ["TELHA"]),
    ("lona", ["LONA"]),
    ("madeira", ["MADEIRA", "TABUA", "CAIBRO", "VIGA", "RIPA"]),
    ("prego", ["PREGO"]),
]

# Valores conferidos pela equipe: ano -> (compras emergenciais, itens de material).
ESPERADO = {2021: (8516, 491), 2023: (7880, 1093), 2024: (13109, 3354)}

COLUNAS_SAIDA = [
    "ano_arquivo", "cd_orgao", "orgao", "nr_licitacao", "ano_licitacao", "modalidade",
    "fundamentacao", "data_abertura", "objeto", "material", "ds_item", "quantidade",
    "unidade", "vl_unit_homologado", "vl_total_homologado", "vl_total_estimado",
]


def eh_emergencial(fundamentacao: str) -> bool:
    f = fundamentacao.strip().upper()
    return f == "A75VIII" or f.startswith("1221") or f == "A24IV"


# Para cada material, uma expressão regular: \b = início de palavra.
# Ex.: \b(TELHA) pega "TELHA" e "TELHAS", mas não "CASTELHANO".
PADROES = [(material, re.compile(r"\b(" + "|".join(trechos) + ")")) for material, trechos in MATERIAIS]


def material_do_item(descricao_normalizada: str):
    for material, padrao in PADROES:
        if padrao.search(descricao_normalizada):
            return material
    return None


def abrir_csv(z: zipfile.ZipFile, nome: str):
    """Abre um CSV de dentro do ZIP como leitor de linhas (sem descompactar no disco)."""
    interno = next(n for n in z.namelist() if n.lower().endswith(nome))
    texto = io.TextIOWrapper(z.open(interno), encoding="utf-8-sig", errors="replace", newline="")
    return csv.reader(texto)


def processar_ano(caminho: Path, escritor, palavras_pegas: dict):
    ano_arquivo = int(re.search(r"(\d{4})", caminho.name).group(1))
    inicio = time.time()

    with zipfile.ZipFile(caminho) as z:
        # 1. Licitações emergenciais, guardadas por chave.
        leitor = abrir_csv(z, "licitacao.csv")
        cab = next(leitor)
        i = {c: cab.index(c) for c in ["CD_ORGAO", "NM_ORGAO", "NR_LICITACAO", "ANO_LICITACAO",
                                       "CD_TIPO_MODALIDADE", "CD_TIPO_FUNDAMENTACAO", "DT_ABERTURA", "DS_OBJETO"]}
        emergenciais = {}
        por_fundamentacao = Counter()
        total_licitacoes = 0
        for linha in leitor:
            total_licitacoes += 1
            fund = linha[i["CD_TIPO_FUNDAMENTACAO"]]
            if not eh_emergencial(fund):
                continue
            por_fundamentacao[fund.strip().upper()] += 1
            chave = (linha[i["CD_ORGAO"]], linha[i["NR_LICITACAO"]], linha[i["ANO_LICITACAO"]],
                     linha[i["CD_TIPO_MODALIDADE"]])
            emergenciais[chave] = linha

        # 2 e 3. Itens: junta à licitação e filtra por material.
        # Colunas pelo ÍNDICE: o item.csv tem nomes repetidos (TP_DOCUMENTO, NR_DOCUMENTO).
        leitor = abrir_csv(z, "item.csv")
        cab = next(leitor)
        j = {c: cab.index(c) for c in ["CD_ORGAO", "NR_LICITACAO", "ANO_LICITACAO", "CD_TIPO_MODALIDADE",
                                       "DS_ITEM", "QT_ITENS", "SG_UNIDADE_MEDIDA", "VL_UNITARIO_HOMOLOGADO",
                                       "VL_TOTAL_HOMOLOGADO", "VL_TOTAL_ESTIMADO"]}
        itens = 0
        por_material = Counter()
        for linha in leitor:
            chave = (linha[j["CD_ORGAO"]], linha[j["NR_LICITACAO"]], linha[j["ANO_LICITACAO"]],
                     linha[j["CD_TIPO_MODALIDADE"]])
            lic = emergenciais.get(chave)
            if lic is None:
                continue
            descricao = linha[j["DS_ITEM"]]
            normalizada = sem_acento(descricao)
            material = material_do_item(normalizada)
            if material is None:
                continue
            itens += 1
            por_material[material] += 1
            # Guarda as palavras inteiras pegas (ex.: TELHA, TELHADO) para conferência.
            for trecho in dict(MATERIAIS)[material]:
                for palavra in re.findall(r"\b" + trecho + r"[A-Z]*", normalizada):
                    palavras_pegas[material][palavra] += 1
            escritor.writerow([
                ano_arquivo, lic[i["CD_ORGAO"]], lic[i["NM_ORGAO"]].strip(), lic[i["NR_LICITACAO"]],
                lic[i["ANO_LICITACAO"]], lic[i["CD_TIPO_MODALIDADE"]], lic[i["CD_TIPO_FUNDAMENTACAO"]].strip(),
                lic[i["DT_ABERTURA"]], " ".join(lic[i["DS_OBJETO"]].split()), material,
                " ".join(descricao.split()), linha[j["QT_ITENS"]], linha[j["SG_UNIDADE_MEDIDA"]].strip(),
                linha[j["VL_UNITARIO_HOMOLOGADO"]], linha[j["VL_TOTAL_HOMOLOGADO"]], linha[j["VL_TOTAL_ESTIMADO"]],
            ])

    esperado = ESPERADO.get(ano_arquivo)
    conferencia = ""
    if esperado:
        ok = esperado == (len(emergenciais), itens)
        conferencia = f"  [esperado {esperado[0]} / {esperado[1]}: {'OK' if ok else 'DIFERENTE'}]"
    print(f"{ano_arquivo}: {total_licitacoes} licitações, {len(emergenciais)} emergenciais, "
          f"{itens} itens de material {dict(por_material)} ({time.time() - inicio:.0f} s){conferencia}", flush=True)
    print(f"      fundamentações: {dict(por_fundamentacao.most_common())}", flush=True)
    return ano_arquivo, len(emergenciais), itens, esperado


def main():
    arquivos = sorted(PASTA.glob("licitacon_*.zip"))
    if not arquivos:
        raise SystemExit(f"Nenhum licitacon_AAAA.zip em {PASTA}.")
    SAIDA.parent.mkdir(parents=True, exist_ok=True)

    palavras_pegas = defaultdict(Counter)
    resumo = []
    with open(SAIDA, "w", newline="", encoding="utf-8") as f:
        escritor = csv.writer(f)
        escritor.writerow(COLUNAS_SAIDA)
        for caminho in arquivos:
            resumo.append(processar_ano(caminho, escritor, palavras_pegas))

    print(f"\nGravado: {SAIDA} ({SAIDA.stat().st_size / 1e6:.1f} MB)")
    print("\nPalavras que contêm cada trecho (para conferir o que a busca pegou):")
    for material, contagem in palavras_pegas.items():
        print(f"  {material}: {dict(contagem.most_common(15))}")

    diferentes = [a for a, emerg, itens, esp in resumo if esp and esp != (emerg, itens)]
    if diferentes:
        print(f"\nATENÇÃO: conferência diferente do esperado em {diferentes}.")
        sys.exit(1)


if __name__ == "__main__":
    main()
