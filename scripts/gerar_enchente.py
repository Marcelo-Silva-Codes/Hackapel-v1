"""
Plano de resposta a enchente em Pelotas: cruza cada domicílio (Censo 2022 / CNEFE) com as áreas
baixas do Decreto 7.072/2025 e com as microrregiões, e localiza UBS, escolas e hospitais.

Entradas (dados/pelotas/):
  residenciais_totais_Pelotas_IBGE_2022.xlsx  todos os endereços (lat/lon)
  residencias_areas_alagadas.xlsx             endereços na mancha da enchente de 2024
  residencias_areas_risco_v07052024.xlsx      endereços no mapa de risco (só para conferência)
  areas_baixas_Cota2M.kml                     faixa de 0 a 2 m (campo Local: dentro/fora do dique)
  areas_baixas_Cota4M.kml                     faixa de 2 a 4 m (NÃO é "até 4 m": abaixo de 4 m = as duas faixas)
  Bairros.kml                                 107 microrregiões
  UBS.kml, ESCOLAS_MUNICIPAIS.kml, ESCOLAS_ESTADUAIS.kml, ESCOLAS_PARTICULARES.kml, HOSPITAIS.kml

Saídas (dados/gerados/):
  enchente_cenarios.csv        casas de cada cenário (total, dentro e fora do dique)
  enchente_microrregioes.csv   casas por cenário em cada microrregião, com o centro da microrregião
  enchente_equipamentos.csv    cada UBS/escola/hospital com faixa de cota, local e microrregião
  enchente_camadas.geojson     cotas, microrregiões e equipamentos, para o mapa do front-end

Domicílio = linha com COD_ESPECI "Domicílio particular", sem repetir COD_UNICO_.
O script confere os números da apresentação oficial do desafio e PARA se algum não bater.

Como rodar (na raiz do projeto):
  python scripts/gerar_enchente.py
"""

import csv
import json
import sys
from collections import Counter, defaultdict
from decimal import Decimal
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from geometria import ler_poligonos_kml, ler_pontos_kml  # noqa: E402
from leitor_xlsx import abas, cabecalho_da_aba, linhas_da_aba, sem_acento  # noqa: E402

PASTA = Path("dados/pelotas")
SAIDA = Path("dados/gerados")

FORA = "Fora do Dique"
DENTRO = "Dentro do Dique"
SEM_COTA = "nenhuma"
# As 107 microrregiões cobrem a área urbana; ~11,7 mil domicílios (zona rural, Colônia Z3, parte do Laranjal) ficam fora.
FORA_DAS_MICRORREGIOES = "Fora das microrregiões urbanas"

# Cenários: id -> (nome, regra que diz se um domicílio/equipamento está no cenário).
# faixa: "0-2", "2-4" ou "nenhuma"; local: "Dentro do Dique", "Fora do Dique" ou ""; alagou: True/False.
CENARIOS = {
    "cota_0_2_fora_dique": ("Faixa de 0 a 2 m, fora do dique",
                            lambda faixa, local, alagou: faixa == "0-2" and local == FORA),
    "abaixo_4_fora_dique": ("Abaixo de 4 m, fora do dique (dique segura)",
                            lambda faixa, local, alagou: faixa in ("0-2", "2-4") and local == FORA),
    "cota_0_2": ("Faixa de 0 a 2 m, dentro e fora do dique",
                 lambda faixa, local, alagou: faixa == "0-2"),
    "igual_2024": ("Igual à enchente de 2024",
                   lambda faixa, local, alagou: alagou),
    "abaixo_4": ("Abaixo de 4 m, dentro e fora do dique (dique falha)",
                 lambda faixa, local, alagou: faixa in ("0-2", "2-4")),
}

# Números da apresentação oficial do desafio.
ESPERADO = {
    "total": 165896, "alagadas_2024": 10680, "mapa_risco": 29651,
    "cota_0_2": 7410, "cota_0_2_dentro": 4930, "cota_0_2_fora": 2480,
    "abaixo_4": 38166, "abaixo_4_dentro": 32305, "abaixo_4_fora": 5861,
}
ESPERADO_EQUIPAMENTOS_ABAIXO_4 = {"UBS": 7, "Escola municipal": 6, "Escola particular": 1, "Hospital": 0}

# Equipamentos alagados em 2024 (lista oficial da apresentação; não há polígono no kit).
# Cada item: (tipo, trecho que identifica o nome, nome oficial).
ALAGADOS_2024 = [
    ("UBS", "SIMOES LOPES", "UBS Simões Lopes"),
    ("UBS", "BRENO", "UBS Dr. Breno A. Nunes"),
    ("Escola municipal", "JEREMIAS", "EMEF Jeremias Froes"),
    ("Escola municipal", "LAQUINTINIE", "EMEF Carlos Laquintinie"),
    ("Escola municipal", "BARRETO", "EMEF D. Francisco de C. Barreto"),
]

ESPECIE_DOMICILIO = sem_acento("Domicílio particular")


def codigo(texto: str) -> int:
    """COD_UNICO_ vem como '73869141' numa planilha e '9.6023171E7' na outra: converte os dois para inteiro exato."""
    return int(Decimal(texto.strip()))


def domicilios(caminho: Path) -> dict:
    """cod_unico -> (lon, lat) dos domicílios particulares (sem repetir código)."""
    nome_aba = next(a for a in abas(str(caminho)) if "COD_UNICO_" in cabecalho_da_aba(str(caminho), a))
    resultado = {}
    for linha in linhas_da_aba(str(caminho), nome_aba):
        if sem_acento(linha.get("COD_ESPECI", "")) != ESPECIE_DOMICILIO or not linha.get("COD_UNICO_"):
            continue
        resultado.setdefault(codigo(linha["COD_UNICO_"]),
                             (float(linha["LONGITUDE"].replace(",", ".")), float(linha["LATITUDE"].replace(",", "."))))
    return resultado


class Mapa:
    """Áreas baixas e microrregiões carregadas dos KML, com as consultas usadas no script."""

    def __init__(self):
        self.cota2 = [(props.get("Local", ""), pol) for props, pols in ler_poligonos_kml(PASTA / "areas_baixas_Cota2M.kml") for pol in pols]
        self.cota4 = [(props.get("Local", ""), pol) for props, pols in ler_poligonos_kml(PASTA / "areas_baixas_Cota4M.kml") for pol in pols]
        self.micro = []
        for props, pols in ler_poligonos_kml(PASTA / "Bairros.kml"):
            nome = props.get("NOMEMICRO") or props.get("LABEL") or props.get("name", "")
            self.micro.append({"codigo": props.get("CODMICRO", props.get("name", "")), "nome": nome,
                               "macro": props.get("NOMEMACRO", ""), "poligonos": pols})
        # 13 microrregiões se chamam "VAZIO URBANO" (códigos diferentes). Para não somar umas nas
        # outras, nomes repetidos ganham o código e a macrorregião: "VAZIO URBANO (FR.3.1, FRAGATA)".
        repetidos = Counter(m["nome"] for m in self.micro)
        for m in self.micro:
            if repetidos[m["nome"]] > 1:
                m["nome"] = f"{m['nome']} ({m['codigo']}, {m['macro']})"

    def cota(self, lon, lat):
        """(faixa, local): primeiro a faixa de 0–2 m; se não, a de 2–4 m; se não, nenhuma."""
        for local, pol in self.cota2:
            if pol.contem(lon, lat):
                return "0-2", local
        for local, pol in self.cota4:
            if pol.contem(lon, lat):
                return "2-4", local
        return SEM_COTA, ""

    def microrregiao(self, lon, lat):
        for m in self.micro:
            if any(p.contem(lon, lat) for p in m["poligonos"]):
                return m["nome"]
        return FORA_DAS_MICRORREGIOES


def conferir(nome, obtido, esperado, erros):
    ok = obtido == esperado
    print(f"  {'OK ' if ok else 'ERRO'} {nome}: {obtido} (esperado {esperado})")
    if not ok:
        erros.append(nome)


def ler_equipamentos(mapa):
    """Lê os 5 KML de equipamentos e classifica cada ponto."""
    fontes = [
        ("UBS", "UBS.kml", lambda p: p.get("NOME", ""), lambda p: f"{p.get('LOGRA', '')}, {p.get('NUMERO', '')}"),
        ("Escola municipal", "ESCOLAS_MUNICIPAIS.kml", lambda p: p.get("nome_1") or p.get("NOME", ""),
         lambda p: p.get("ENDERECO1", "")),
        ("Escola estadual", "ESCOLAS_ESTADUAIS.kml", lambda p: p.get("NOME", ""), lambda p: p.get("ENDERECO", "")),
        ("Escola particular", "ESCOLAS_PARTICULARES.kml", lambda p: p.get("NOME", ""), lambda p: p.get("ENDERECO", "")),
        ("Hospital", "HOSPITAIS.kml", lambda p: p.get("NOME", ""),
         lambda p: f"{p.get('NOME_LOGRA', '')}, {p.get('Nº', '')}"),
    ]
    equipamentos = []
    for tipo, arquivo, nome, endereco in fontes:
        caminho = PASTA / arquivo
        if not caminho.exists():
            print(f"  (arquivo {arquivo} não encontrado: {tipo} fica de fora)")
            continue
        for props, lon, lat in ler_pontos_kml(caminho):
            faixa, local = mapa.cota(lon, lat)
            equipamentos.append({"tipo": tipo, "nome": nome(props).strip(), "endereco": endereco(props).strip(" ,"),
                                 "latitude": lat, "longitude": lon, "faixa_cota": faixa, "local": local,
                                 "microrregiao": mapa.microrregiao(lon, lat), "alagado_2024": False})
    return equipamentos


def marcar_alagados_2024(equipamentos, erros):
    for tipo, trecho, oficial in ALAGADOS_2024:
        achados = [e for e in equipamentos if e["tipo"] == tipo and trecho in sem_acento(e["nome"])]
        if len(achados) != 1:
            print(f"  ERRO alagado 2024 '{oficial}': {len(achados)} equipamentos com '{trecho}' "
                  f"({[e['nome'] for e in achados]})")
            erros.append(oficial)
            continue
        achados[0]["alagado_2024"] = True
        print(f"  OK  alagado 2024 '{oficial}' -> {achados[0]['nome']} (faixa {achados[0]['faixa_cota']}, "
              f"{achados[0]['local'] or 'fora das cotas'})")


def geojson_poligonos(pols):
    """Lista de Poligono -> coordenadas de MultiPolygon (externo + buracos, 6 casas decimais)."""
    def anel(a):
        return [[round(x, 6), round(y, 6)] for x, y in a.pontos]
    return [[anel(p.externo)] + [anel(b) for b in p.buracos] for p in pols]


def main():
    erros = []
    mapa = Mapa()
    print(f"Cota 0–2 m: {len(mapa.cota2)} polígonos; cota 2–4 m: {len(mapa.cota4)} polígonos; "
          f"microrregiões: {len(mapa.micro)}")

    # 1. Domicílios: totais, alagados em 2024 e mapa de risco.
    totais = domicilios(PASTA / "residenciais_totais_Pelotas_IBGE_2022.xlsx")
    alagados = domicilios(PASTA / "residencias_areas_alagadas.xlsx")
    risco = domicilios(PASTA / "residencias_areas_risco_v07052024.xlsx")
    print(f"Alagados de 2024 que também estão nos totais: {len(set(alagados) & set(totais))} de {len(alagados)}")

    # 2. Classifica cada domicílio (os alagados de 2024 que não estão nos totais entram com as próprias coordenadas).
    todos = dict(totais)
    for cod, ponto in alagados.items():
        todos.setdefault(cod, ponto)
    casas = []  # (faixa, local, alagou, microrregiao)
    for cod, (lon, lat) in todos.items():
        faixa, local = mapa.cota(lon, lat)
        casas.append((faixa, local, cod in alagados, mapa.microrregiao(lon, lat), cod in totais))

    # 3. Conferências.
    print("\nConferências (apresentação oficial):")
    conferir("total de domicílios", len(totais), ESPERADO["total"], erros)
    conferir("alagados em 2024", len(alagados), ESPERADO["alagadas_2024"], erros)
    conferir("mapa de risco", len(risco), ESPERADO["mapa_risco"], erros)
    nos_totais = [c for c in casas if c[4]]
    c02 = [c for c in nos_totais if c[0] == "0-2"]
    a4 = [c for c in nos_totais if c[0] in ("0-2", "2-4")]
    conferir("cota 0–2 m", len(c02), ESPERADO["cota_0_2"], erros)
    conferir("cota 0–2 m dentro do dique", sum(c[1] == DENTRO for c in c02), ESPERADO["cota_0_2_dentro"], erros)
    conferir("cota 0–2 m fora do dique", sum(c[1] == FORA for c in c02), ESPERADO["cota_0_2_fora"], erros)
    conferir("abaixo de 4 m", len(a4), ESPERADO["abaixo_4"], erros)
    conferir("abaixo de 4 m dentro do dique", sum(c[1] == DENTRO for c in a4), ESPERADO["abaixo_4_dentro"], erros)
    conferir("abaixo de 4 m fora do dique", sum(c[1] == FORA for c in a4), ESPERADO["abaixo_4_fora"], erros)

    # 4. Equipamentos.
    print("\nEquipamentos:")
    equipamentos = ler_equipamentos(mapa)
    print(f"  lidos: {dict(Counter(e['tipo'] for e in equipamentos))}")
    abaixo4 = Counter(e["tipo"] for e in equipamentos if e["faixa_cota"] != SEM_COTA)
    for tipo, n in ESPERADO_EQUIPAMENTOS_ABAIXO_4.items():
        conferir(f"{tipo} abaixo de 4 m", abaixo4.get(tipo, 0), n, erros)
    print(f"  (sem número oficial) Escola estadual abaixo de 4 m: {abaixo4.get('Escola estadual', 0)}")
    marcar_alagados_2024(equipamentos, erros)

    if erros:
        print(f"\nPAROU: conferências diferentes do esperado: {erros}")
        sys.exit(1)

    # 5. Saídas.
    SAIDA.mkdir(parents=True, exist_ok=True)
    por_cenario = {}
    por_micro = defaultdict(Counter)
    domicilios_micro = Counter()
    for faixa, local, alagou, micro, no_total in casas:
        if no_total:
            domicilios_micro[micro] += 1
        for cid, (_, regra) in CENARIOS.items():
            if regra(faixa, local, alagou):
                r = por_cenario.setdefault(cid, Counter())
                r["total"] += 1
                r["dentro" if local == DENTRO else "fora" if local == FORA else "sem_cota"] += 1
                por_micro[micro][cid] += 1

    with open(SAIDA / "enchente_cenarios.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["cenario", "nome", "casas", "dentro_dique", "fora_dique", "sem_cota"])
        for cid, (nome, _) in CENARIOS.items():
            r = por_cenario.get(cid, Counter())
            w.writerow([cid, nome, r["total"], r["dentro"], r["fora"], r["sem_cota"]])

    centros = {}
    with open(SAIDA / "enchente_microrregioes.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["codigo", "microrregiao", "macrorregiao", "latitude", "longitude", "domicilios"] + list(CENARIOS))
        for m in sorted(mapa.micro, key=lambda m: m["nome"]):
            maior = max(m["poligonos"], key=lambda p: (p.externo.xmax - p.externo.xmin) * (p.externo.ymax - p.externo.ymin))
            lon, lat = maior.centroide()
            centros[m["nome"]] = (lat, lon)
            w.writerow([m["codigo"], m["nome"], m["macro"], f"{lat:.6f}", f"{lon:.6f}", domicilios_micro[m["nome"]]]
                       + [por_micro[m["nome"]][c] for c in CENARIOS])
        # Linha extra para quem fica fora das 107 microrregiões (sem polígono, logo sem centro):
        # assim a soma das linhas fecha com o total de cada cenário.
        w.writerow(["-", FORA_DAS_MICRORREGIOES, "", "", "", domicilios_micro[FORA_DAS_MICRORREGIOES]]
                   + [por_micro[FORA_DAS_MICRORREGIOES][c] for c in CENARIOS])

    with open(SAIDA / "enchente_equipamentos.csv", "w", newline="", encoding="utf-8") as f:
        campos = ["tipo", "nome", "endereco", "latitude", "longitude", "faixa_cota", "local", "microrregiao", "alagado_2024"]
        w = csv.DictWriter(f, fieldnames=campos)
        w.writeheader()
        for e in equipamentos:
            w.writerow({**e, "latitude": f"{e['latitude']:.6f}", "longitude": f"{e['longitude']:.6f}",
                        "alagado_2024": "sim" if e["alagado_2024"] else "nao"})

    # GeoJSON para o mapa.
    features = []
    for arquivo, faixa in (("areas_baixas_Cota2M.kml", "0-2"), ("areas_baixas_Cota4M.kml", "2-4")):
        for props, pols in ler_poligonos_kml(PASTA / arquivo):
            features.append({"type": "Feature", "properties": {"camada": "cota", "faixaCota": faixa,
                                                               "local": props.get("Local", "")},
                             "geometry": {"type": "MultiPolygon", "coordinates": geojson_poligonos(pols)}})
    for m in mapa.micro:
        props = {"camada": "microrregiao", "nome": m["nome"], "macrorregiao": m["macro"],
                 "domicilios": domicilios_micro[m["nome"]]}
        props.update({f"casas_{c}": por_micro[m["nome"]][c] for c in CENARIOS})
        features.append({"type": "Feature", "properties": props,
                         "geometry": {"type": "MultiPolygon", "coordinates": geojson_poligonos(m["poligonos"])}})
    for e in equipamentos:
        features.append({"type": "Feature",
                         "properties": {"camada": "equipamento", "tipo": e["tipo"], "nome": e["nome"],
                                        "endereco": e["endereco"], "faixaCota": e["faixa_cota"], "local": e["local"],
                                        "microrregiao": e["microrregiao"], "alagadoEm2024": e["alagado_2024"]},
                         "geometry": {"type": "Point", "coordinates": [round(e["longitude"], 6), round(e["latitude"], 6)]}})
    with open(SAIDA / "enchente_camadas.geojson", "w", encoding="utf-8") as f:
        json.dump({"type": "FeatureCollection", "features": features}, f, ensure_ascii=False, separators=(",", ":"))

    print("\nCenários:")
    for cid, (nome, _) in CENARIOS.items():
        r = por_cenario.get(cid, Counter())
        print(f"  {cid:20} {r['total']:>6} casas (dentro {r['dentro']}, fora {r['fora']}, sem cota {r['sem_cota']})")
        top = sorted(((por_micro[m][cid], m) for m in por_micro if por_micro[m][cid]), reverse=True)[:3]
        print(f"  {'':20} mais atingidas: {[(m, n) for n, m in top]}")
    sem_micro = domicilios_micro.get(FORA_DAS_MICRORREGIOES, 0)
    print(f"\nDomicílios fora das 107 microrregiões: {sem_micro}")
    print(f"Gravados em {SAIDA}: enchente_cenarios.csv, enchente_microrregioes.csv, enchente_equipamentos.csv, "
          f"enchente_camadas.geojson ({(SAIDA / 'enchente_camadas.geojson').stat().st_size / 1e6:.1f} MB)")


if __name__ == "__main__":
    main()
