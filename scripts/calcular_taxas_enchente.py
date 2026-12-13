"""
Calcula, a partir de COMPRAS REAIS de prefeituras do RS em enchentes, quanto de cada material de
abrigo foi comprado por casa atingida. Serve para os materiais que Pelotas não comprou em 2024
(cobertor, travesseiro, lençol, cesta básica, água mineral, kit de higiene, fralda, kit de
limpeza, caixa d'água).

Entradas: dados/licitacon/licitacon_*.zip e dados/gerados/eventos_brasil_com_danos.csv
Saída:    dados/gerados/taxas_enchente.csv

Passo a passo:
  1. Compras emergenciais (mesma regra de extrair_itens_licitacon.py) de prefeituras ("PM DE ...").
  2. Itens cuja descrição tem uma palavra que COMEÇA com o nome do material (como já fazemos);
     serviços ficam de fora (mesmo filtro de cruzar_eventos_compras.py).
  3. Cada material é contado numa unidade só: a mais comum nas compras dele (UN e KIT contam
     juntos para cestas e kits), ou a escolhida pela equipe (fralda em pacote). Itens em outras
     unidades são mostrados, mas não somados: somar "fardo" com "unidade" daria um número sem sentido.
  4. Cada compra é ligada ao evento de ENCHENTE (inundação, alagamento, enxurrada ou chuva
     intensa) mais recente do mesmo município, até 90 dias antes da compra.
  5. Por evento: unidades compradas ÷ casas atingidas (só eventos com pelo menos 20 casas).
     A taxa do material é a MEDIANA entre os eventos; "eventos" = quantos entraram na conta.
     Também saem os quartis P25 e P75: a FAIXA do que as prefeituras compraram (metade dos
     eventos fica entre eles). O Java usa a faixa como mínimo e máximo de referência.

Água mineral: é comprada em garrafa de 500 ml, galão de 5 L, bombona de 20 L, fardo... Somar
"unidades" disso não tem sentido (era 0,58 "unidade" por casa). Por isso a água é convertida
para LITROS lendo o volume na descrição (ex.: "500ML", "20 LITROS", "FARDO COM 12"). Item sem
volume na descrição, ou que não é água (vasilhame vazio, refeição), fica de fora.

Como rodar (na raiz do projeto; leva alguns minutos):
  python scripts/calcular_taxas_enchente.py
"""

import csv
import re
import sys
import zipfile
from bisect import bisect_right
from collections import Counter, defaultdict
from datetime import date, timedelta
from pathlib import Path
from statistics import median, quantiles

sys.path.insert(0, str(Path(__file__).resolve().parent))
from cruzar_eventos_compras import eh_servico, nome_municipio  # noqa: E402
from extrair_itens_licitacon import abrir_csv, eh_emergencial  # noqa: E402
from leitor_xlsx import sem_acento  # noqa: E402

PASTA = Path("dados/licitacon")
EVENTOS = Path("dados/gerados/eventos_brasil_com_danos.csv")
SAIDA = Path("dados/gerados/taxas_enchente.csv")

TIPOS_ENCHENTE = {"inundacao", "alagamento", "enxurrada", "chuva_intensa"}
JANELA_DIAS = 90
MIN_CASAS = 20

# material -> (expressão na descrição, categoria). \b = início de palavra.
MATERIAIS = {
    "colchao": (r"\bCOLCHA", "dormitorio"),           # só para comparar com Pelotas 2024
    "cobertor": (r"\bCOBERTO(R|RES)\b", "dormitorio"),
    "travesseiro": (r"\bTRAVESSEIRO", "dormitorio"),
    "lencol": (r"\bLENCO(L|IS)\b", "dormitorio"),
    "cesta_basica": (r"\bCESTAS? (DE ALIMENTOS|BASICAS?)\b", "alimentacao"),
    "agua_mineral": (r"\bAGUA MINERAL", "alimentacao"),
    "kit_higiene": (r"\b(KIT|KITS) (DE )?HIGIENE", "higiene"),
    "fralda": (r"\bFRALDA", "higiene"),
    "kit_limpeza": (r"\b(KIT|KITS) (DE )?LIMPEZA", "limpeza"),
    "caixa_dagua": (r"\bCAIXAS? (D ?'?|DE )AGUA", "estrutura_abrigo"),
}
PADROES = {m: re.compile(p) for m, (p, _) in MATERIAIS.items()}
# Cestas e kits: "UN" e "KIT" querem dizer a mesma coisa (uma cesta, um kit).
UNIDADES_EQUIVALENTES = {"KIT": "UN"}
# Unidade escolhida pela equipe, no lugar da mais comum. Fralda em pacote: mais fácil de comprar e
# distribuir do que fralda avulsa (UN). Usa só as compras feitas em pacote, sem converter.
UNIDADE_FIXA = {"fralda": "PAC", "agua_mineral": "L"}

# --- Água em litros ---
# Volume de uma embalagem: número + ML/L/LT/LTS/LITRO(S). Ex.: "500ML", "1,5 L", "20 LITROS".
VOLUME = re.compile(r"(\d+(?:[.,]\d+)?)\s*(ML|LITROS?|LTS?|L)\b")
# Embalagens por fardo/caixa/pacote. Ex.: "FARDOS COM 12 UNIDADE", "FARDO CONTENDO 12", "CAIXA C/ 48", "12 X 500ML".
POR_FARDO = re.compile(r"(?:FARDOS?|CAIXAS?|PACOTES?|PCT)\s*(?:COM|C/|DE|CONTENDO)\s*(\d+)|(\d+)\s*X\s*\d")
# Itens que têm "água mineral" na descrição mas não são água para beber.
NAO_E_AGUA = re.compile(r"VASILHAME|\(CASCO\)|CASCO\) DE|REFRIGERANTE|ALMOCO|JANTA|TRANSPORTE|COPO")


def litros_de_agua(descricao, quantidade, unidade):
    """Litros de água de um item de compra, ou None se não dá para saber (fica de fora)."""
    d = sem_acento(descricao).upper()
    if NAO_E_AGUA.search(d):
        return None
    if unidade in ("L", "LT", "LTS", "LITRO"):
        return quantidade  # já comprado em litros
    m = VOLUME.search(d)
    if not m:
        return None  # "ÁGUA MINERAL" sem volume: não dá para converter
    litros = float(m.group(1).replace(",", "."))
    if m.group(2) == "ML":
        litros /= 1000
    f = POR_FARDO.search(d)
    if f:
        litros *= int(f.group(1) or f.group(2))
    elif unidade in ("FD", "CX", "PAC", "PCT"):
        return None  # fardo sem dizer quantas garrafas tem
    return quantidade * litros


def ler_eventos_enchente():
    """Município normalizado -> eventos de enchente do RS ordenados por data."""
    por_municipio = defaultdict(list)
    with open(EVENTOS, encoding="utf-8", newline="") as f:
        for e in csv.DictReader(f):
            if e["uf"] == "RS" and e["tipo"] in TIPOS_ENCHENTE:
                e["data_obj"] = date.fromisoformat(e["data"])
                e["casas"] = int(e["casas_danificadas"]) + int(e["casas_destruidas"])
                por_municipio[nome_municipio(e["municipio"])].append(e)
    for lista in por_municipio.values():
        lista.sort(key=lambda e: e["data_obj"])
    return por_municipio


agua_fora = []  # itens de água que não deu para converter em litros (mostrados no fim)


def ler_compras():
    """Lista de itens: (municipio, data_abertura, material, quantidade, unidade, descricao)."""
    itens = []
    for caminho in sorted(PASTA.glob("licitacon_*.zip")):
        with zipfile.ZipFile(caminho) as z:
            leitor = abrir_csv(z, "licitacao.csv")
            cab = next(leitor)
            i = {c: cab.index(c) for c in ["CD_ORGAO", "NM_ORGAO", "NR_LICITACAO", "ANO_LICITACAO",
                                           "CD_TIPO_MODALIDADE", "CD_TIPO_FUNDAMENTACAO", "DT_ABERTURA"]}
            licitacoes = {}
            for l in leitor:
                orgao = sem_acento(l[i["NM_ORGAO"]])
                abertura = l[i["DT_ABERTURA"]][:10]
                if not (eh_emergencial(l[i["CD_TIPO_FUNDAMENTACAO"]]) and orgao.startswith("PM DE ")
                        and abertura >= "2000"):  # há datas de preenchimento como 1800-01-01
                    continue
                chave = (l[i["CD_ORGAO"]], l[i["NR_LICITACAO"]], l[i["ANO_LICITACAO"]], l[i["CD_TIPO_MODALIDADE"]])
                licitacoes[chave] = (nome_municipio(l[i["NM_ORGAO"]].strip()[6:]), date.fromisoformat(abertura))

            leitor = abrir_csv(z, "item.csv")
            cab = next(leitor)
            j = {}
            for n, c in enumerate(cab):
                j.setdefault(c, n)  # item.csv tem colunas com nome repetido: fica a primeira
            for l in leitor:
                chave = (l[j["CD_ORGAO"]], l[j["NR_LICITACAO"]], l[j["ANO_LICITACAO"]], l[j["CD_TIPO_MODALIDADE"]])
                lic = licitacoes.get(chave)
                if lic is None:
                    continue
                descricao = sem_acento(l[j["DS_ITEM"]])
                if eh_servico(descricao):
                    continue
                material = next((m for m, p in PADROES.items() if p.search(descricao)), None)
                if material is None:
                    continue
                try:
                    quantidade = float(l[j["QT_ITENS"]] or 0)
                except ValueError:
                    continue
                unidade = l[j["SG_UNIDADE_MEDIDA"]].strip().upper()
                unidade = UNIDADES_EQUIVALENTES.get(unidade, unidade)
                if material == "agua_mineral":
                    litros = litros_de_agua(descricao, quantidade, unidade)
                    if litros is None:
                        agua_fora.append(" ".join(l[j["DS_ITEM"]].split())[:80])
                        continue
                    quantidade, unidade = litros, "L"
                itens.append((lic[0], lic[1], material, quantidade, unidade, " ".join(l[j["DS_ITEM"]].split())))
        print(f"  {caminho.name}: {len(itens)} itens acumulados", flush=True)
    return itens


def main():
    eventos = ler_eventos_enchente()
    print("Lendo compras do LicitaCon...")
    itens = ler_compras()

    # 3. Unidade de cada material = a mais comum.
    unidades = defaultdict(Counter)
    for _, _, material, _, unidade, _ in itens:
        unidades[material][unidade] += 1
    unidade_de = {m: UNIDADE_FIXA.get(m, c.most_common(1)[0][0]) for m, c in unidades.items()}

    # 4. Liga cada item ao evento de enchente (mesmo município, até 90 dias antes).
    por_evento = defaultdict(Counter)   # (municipio, data) -> material -> quantidade
    casas_evento = {}
    anos_evento = {}
    exemplos = {}
    ligados = Counter()
    for municipio, abertura, material, quantidade, unidade, descricao in itens:
        if unidade != unidade_de[material]:
            continue
        lista = eventos.get(municipio)
        if not lista:
            continue
        datas = [e["data_obj"] for e in lista]
        pos = bisect_right(datas, abertura) - 1
        if pos < 0 or abertura - lista[pos]["data_obj"] > timedelta(days=JANELA_DIAS):
            continue
        e = lista[pos]
        chave = (e["municipio"], e["data"])
        por_evento[chave][material] += quantidade
        casas_evento[chave] = e["casas"]
        anos_evento[chave] = e["data"][:4]
        exemplos.setdefault(material, descricao)
        ligados[material] += 1

    # 5. Mediana por material.
    linhas = []
    for material, (_, categoria) in MATERIAIS.items():
        taxas = [(q[material] / casas_evento[k], anos_evento[k]) for k, q in por_evento.items()
                 if q[material] > 0 and casas_evento[k] >= MIN_CASAS]
        if not taxas:
            linhas.append([material, categoria, unidade_de.get(material, ""), "", "", "", 0, "", ""])
            continue
        valores = [t for t, _ in taxas]
        # Quartis "inclusive": com poucos eventos ficam dentro do que foi observado (nunca abaixo
        # do menor nem acima do maior). Com 1 evento, a faixa é o próprio valor.
        p25, _, p75 = quantiles(valores, n=4, method="inclusive") if len(valores) > 1 else valores * 3
        anos = Counter(a for _, a in taxas)
        linhas.append([material, categoria, unidade_de[material], f"{median(valores):.4f}", f"{p25:.4f}",
                       f"{p75:.4f}", len(taxas), " ".join(f"{a}:{n}" for a, n in sorted(anos.items())),
                       exemplos.get(material, "")[:120]])

    with open(SAIDA, "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["material", "categoria", "unidade", "taxa_por_casa", "p25", "p75", "eventos", "anos", "exemplo"])
        w.writerows(linhas)

    print(f"\nEventos de enchente do RS com compra ligada: {len(por_evento)}")
    print(f"\n{'material':14} {'unid':5} {'p25':>9} {'mediana':>9} {'p75':>9} {'eventos':>8}  anos")
    for material, _, unidade, taxa, p25, p75, n, anos, _ in linhas:
        print(f"{material:14} {unidade:5} {p25 or '—':>9} {taxa or '—':>9} {p75 or '—':>9} {n:>8}  {anos}")
    print(f"\nItens de água sem volume ou que não são água (fora da conta): {len(agua_fora)}")
    for d in agua_fora[:15]:
        print(f"  {d}")
    print("\nUnidades deixadas de fora (não somadas):")
    for m, c in unidades.items():
        fora = {u: n for u, n in c.items() if u != unidade_de[m]}
        if fora:
            print(f"  {m}: {fora}")
    print(f"\nGravado: {SAIDA}")


if __name__ == "__main__":
    main()
