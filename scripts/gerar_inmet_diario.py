"""
Agrega as medições HORÁRIAS das estações automáticas do INMET em valores DIÁRIOS:
chuva total do dia e rajada de vento máxima do dia.

Entrada:  dados/inmet/inmet_AAAA.zip  (centenas de CSVs, um por estação, lidos sem descompactar)
Saídas:   dados/gerados/inmet_diario.csv    codigo, estacao, uf, latitude, longitude, data, chuva_mm, rajada_max_ms
          dados/gerados/inmet_estacoes.csv  uma linha por estação, com período coberto

Formato de cada CSV do INMET (latin-1, separador ";", decimal ","):
  - 8 linhas de cabeçalho com "RÓTULO:;valor" (região, UF, estação, código, latitude,
    longitude, altitude, fundação), sempre nessa ordem. O rótulo muda conforme o ano
    (com acento, sem acento ou com "?"), por isso o script lê pela posição.
  - 1 linha com os nomes das colunas; depois uma linha por hora.
  - A data vem como 2015-01-01 (anos antigos) ou 2026/01/01 (anos novos).
  - Dado faltante vem como -9999 ou vazio; valores como ",5" querem dizer 0,5.

Regras da agregação:
  - chuva_mm = soma da "PRECIPITAÇÃO TOTAL, HORÁRIO" das horas válidas (vazias e negativas ignoradas);
  - rajada_max_ms = maior "VENTO, RAJADA MAXIMA" das horas válidas;
  - se o dia não tem nenhuma hora válida, o campo fica vazio (não é zero: é "sem medição");
  - o dia é o dia em UTC, como vem no arquivo (3 h à frente do horário de Brasília).

Como rodar (na raiz do projeto; leva alguns minutos):
  python scripts/gerar_inmet_diario.py
"""

import csv
import io
import re
import sys
import time
import zipfile
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from leitor_xlsx import sem_acento  # noqa: E402

PASTA = Path("dados/inmet")
SAIDA_DIARIO = Path("dados/gerados/inmet_diario.csv")
SAIDA_ESTACOES = Path("dados/gerados/inmet_estacoes.csv")

ESTACAO_PELOTAS = "A887"  # Capão do Leão (Pelotas), usada no resumo para conferência
DATA = re.compile(r"^(\d{4})[-/](\d{2})[-/](\d{2})$")


def numero(texto: str):
    """'12,4' -> 12.4; ',5' -> 0.5; vazio, -9999 ou negativo -> None (dado inválido)."""
    texto = texto.strip()
    if not texto:
        return None
    try:
        valor = float(texto.replace(",", "."))
    except ValueError:
        return None
    return valor if valor >= 0 else None


# As 8 linhas de cabeçalho vêm sempre nesta ordem. Lemos pela POSIÇÃO, e não pelo rótulo,
# porque o rótulo muda entre os anos: "ESTAÇÃO", "ESTACAO" e, em 2019, "ESTAC?O" (acento
# trocado por "?" no próprio arquivo do INMET).
CAMPOS_CABECALHO = ["REGIAO", "UF", "ESTACAO", "CODIGO (WMO)", "LATITUDE", "LONGITUDE", "ALTITUDE", "FUNDACAO"]


def ler_cabecalho(linhas: list) -> dict:
    """As 8 primeiras linhas viram {campo: valor}, pela posição de cada linha."""
    info = {}
    for campo, linha in zip(CAMPOS_CABECALHO, linhas):
        partes = linha.rstrip("\r\n").split(";")
        info[campo] = partes[1].strip() if len(partes) > 1 else ""
    return info


def coordenada(texto: str) -> str:
    return texto.replace(",", ".").strip()


def processar_arquivo(z, nome, ja_vistos, escritor, estacoes, pelotas_maio_2024):
    """Agrega um CSV de estação. Devolve (dias gravados, dias repetidos ignorados)."""
    with z.open(nome) as bruto:
        texto = io.TextIOWrapper(bruto, encoding="latin-1", newline="")
        cabecalho = [next(texto) for _ in range(8)]
        info = ler_cabecalho(cabecalho)
        colunas = [sem_acento(c) for c in next(texto).rstrip("\r\n").split(";")]

        codigo = info.get("CODIGO (WMO)", "")
        estacao = info.get("ESTACAO", "")
        uf = info.get("UF", "")
        lat = coordenada(info.get("LATITUDE", ""))
        lon = coordenada(info.get("LONGITUDE", ""))
        col_chuva = next(i for i, c in enumerate(colunas) if "PRECIPITA" in c)
        col_rajada = next(i for i, c in enumerate(colunas) if "RAJADA" in c)

        # data -> [soma da chuva, horas válidas de chuva, rajada máxima]
        dias = {}
        for linha in texto:
            partes = linha.rstrip("\r\n").split(";")
            m = DATA.match(partes[0].strip())
            if not m:
                continue
            data = f"{m.group(1)}-{m.group(2)}-{m.group(3)}"
            dia = dias.setdefault(data, [0.0, 0, None])
            chuva = numero(partes[col_chuva]) if len(partes) > col_chuva else None
            if chuva is not None:
                dia[0] += chuva
                dia[1] += 1
            rajada = numero(partes[col_rajada]) if len(partes) > col_rajada else None
            if rajada is not None and (dia[2] is None or rajada > dia[2]):
                dia[2] = rajada

    gravados = repetidos = 0
    reg = estacoes.setdefault(codigo, {"estacao": estacao, "uf": uf, "latitude": lat, "longitude": lon,
                                       "altitude": coordenada(info.get("ALTITUDE", "")),
                                       "primeiro_dia": None, "ultimo_dia": None, "dias_com_dado": 0})
    for data in sorted(dias):
        soma, horas, rajada = dias[data]
        if horas == 0 and rajada is None:
            continue  # dia sem nenhuma medição válida: não grava
        if (codigo, data) in ja_vistos:
            repetidos += 1
            continue
        ja_vistos.add((codigo, data))
        chuva_txt = f"{soma:.1f}" if horas > 0 else ""
        rajada_txt = f"{rajada:.1f}" if rajada is not None else ""
        escritor.writerow([codigo, estacao, uf, lat, lon, data, chuva_txt, rajada_txt])
        gravados += 1
        reg["dias_com_dado"] += 1
        reg["primeiro_dia"] = min(filter(None, [reg["primeiro_dia"], data]))
        reg["ultimo_dia"] = max(filter(None, [reg["ultimo_dia"], data]))
        if codigo == ESTACAO_PELOTAS and "2024-04-25" <= data <= "2024-05-31":
            pelotas_maio_2024.append((data, chuva_txt, rajada_txt))
    return gravados, repetidos


def main():
    arquivos = sorted(PASTA.glob("inmet_*.zip"))
    if not arquivos:
        raise SystemExit(f"Nenhum inmet_AAAA.zip em {PASTA}.")
    SAIDA_DIARIO.parent.mkdir(parents=True, exist_ok=True)

    estacoes = {}
    pelotas_maio_2024 = []
    total_linhas = total_repetidos = 0
    problemas = Counter()

    with open(SAIDA_DIARIO, "w", newline="", encoding="utf-8") as f:
        escritor = csv.writer(f)
        escritor.writerow(["codigo", "estacao", "uf", "latitude", "longitude", "data", "chuva_mm", "rajada_max_ms"])
        for caminho in arquivos:
            inicio = time.time()
            ja_vistos = set()  # duplicatas só podem ocorrer dentro do mesmo ano (mesmo ZIP)
            linhas_ano = repetidos_ano = arquivos_ano = 0
            with zipfile.ZipFile(caminho) as z:
                for nome in z.namelist():
                    if not nome.upper().endswith(".CSV"):
                        continue
                    arquivos_ano += 1
                    try:
                        g, r = processar_arquivo(z, nome, ja_vistos, escritor, estacoes, pelotas_maio_2024)
                    except (StopIteration, ValueError) as e:
                        problemas[f"{caminho.name}: {Path(nome).name} ({type(e).__name__})"] += 1
                        continue
                    linhas_ano += g
                    repetidos_ano += r
            total_linhas += linhas_ano
            total_repetidos += repetidos_ano
            print(f"{caminho.name}: {arquivos_ano} estações, {linhas_ano} dias gravados, "
                  f"{repetidos_ano} dias repetidos ignorados ({time.time() - inicio:.0f} s)", flush=True)

    with open(SAIDA_ESTACOES, "w", newline="", encoding="utf-8") as f:
        escritor = csv.writer(f)
        escritor.writerow(["codigo", "estacao", "uf", "latitude", "longitude", "altitude",
                           "primeiro_dia", "ultimo_dia", "dias_com_dado"])
        for codigo in sorted(estacoes):
            e = estacoes[codigo]
            escritor.writerow([codigo, e["estacao"], e["uf"], e["latitude"], e["longitude"], e["altitude"],
                               e["primeiro_dia"], e["ultimo_dia"], e["dias_com_dado"]])

    print(f"\nGravado: {SAIDA_DIARIO} ({total_linhas} linhas, {SAIDA_DIARIO.stat().st_size / 1e6:.0f} MB)")
    print(f"Gravado: {SAIDA_ESTACOES} ({len(estacoes)} estações)")
    print(f"Dias repetidos ignorados: {total_repetidos}")
    print(f"Estações por UF: {dict(Counter(e['uf'] for e in estacoes.values()).most_common())}")
    if problemas:
        print(f"Arquivos que não puderam ser lidos: {dict(problemas)}")
    p = estacoes.get(ESTACAO_PELOTAS)
    if p:
        print(f"\nPelotas ({ESTACAO_PELOTAS}, {p['estacao']}): {p['primeiro_dia']} a {p['ultimo_dia']}, "
              f"{p['dias_com_dado']} dias com dado")
        chuvosos = sorted((d for d in pelotas_maio_2024 if d[1]), key=lambda d: -float(d[1]))[:8]
        print(f"  Dias mais chuvosos de 25/04 a 31/05/2024: {chuvosos}")
        print(f"  Dias com dado nesse período: {len(pelotas_maio_2024)} de 37")


if __name__ == "__main__":
    main()
