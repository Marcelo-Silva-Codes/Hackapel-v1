"""
Liga cada desastre do Atlas à chuva e ao vento medidos pela estação do INMET mais próxima.

Entradas (todas em dados/gerados/):
  eventos_brasil_com_danos.csv   eventos (gerar_csv_eventos.py)
  populacao_municipios.csv       população por cod_ibge (gerar_csv_eventos.py)
  municipios_coordenadas.csv     latitude/longitude de cada município (repositório kelvins/municipios-brasileiros)
  inmet_estacoes.csv             estações e coordenadas (gerar_inmet_diario.py)
  inmet_diario.csv               chuva e rajada por dia de Brasília (gerar_inmet_diario.py)
Saída:
  eventos_com_clima.csv          só os eventos com estação a até 50 km E com medição nos 3 dias

Para cada evento:
  1. Pega as coordenadas do município (pelo cod_ibge).
  2. Lista as estações a até 50 km (distância em linha reta pela fórmula de haversine,
     que considera a curvatura da Terra), da mais próxima para a mais distante.
  3. Usa a primeira estação que mediu chuva nos 3 dias (véspera, dia do evento e dia seguinte)
     e ao menos uma rajada. Se a mais próxima estava desligada, passa para a seguinte.
  4. Calcula:
       chuva_dia  = chuva no dia do evento (mm)
       chuva_3d   = soma da chuva da véspera ao dia seguinte (mm)
       rajada_max = maior rajada desses 3 dias (m/s)
Por que 3 dias? A data registrada no Atlas nem sempre é o dia exato da chuva mais forte, e um
ciclone costuma durar mais de um dia.

Como rodar (na raiz do projeto):
  python scripts/gerar_eventos_clima.py
"""

import csv
import math
from collections import Counter, defaultdict
from datetime import date, timedelta
from pathlib import Path

PASTA = Path("dados/gerados")
EVENTOS = PASTA / "eventos_brasil_com_danos.csv"
POPULACAO = PASTA / "populacao_municipios.csv"
COORDENADAS = PASTA / "municipios_coordenadas.csv"
ESTACOES = PASTA / "inmet_estacoes.csv"
DIARIO = PASTA / "inmet_diario.csv"
SAIDA = PASTA / "eventos_com_clima.csv"

RAIO_KM = 50.0
RAIO_TERRA_KM = 6371.0


def distancia_km(lat1, lon1, lat2, lon2):
    """Haversine: distância entre dois pontos na superfície da Terra, em km."""
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = p2 - p1
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * RAIO_TERRA_KM * math.asin(math.sqrt(a))


def ler_csv(caminho):
    with open(caminho, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def main():
    eventos = ler_csv(EVENTOS)
    populacao = {r["cod_ibge"]: int(r["populacao"]) for r in ler_csv(POPULACAO)}
    coordenadas = {r["codigo_ibge"]: (float(r["latitude"]), float(r["longitude"])) for r in ler_csv(COORDENADAS)}
    estacoes = [e for e in ler_csv(ESTACOES) if e["latitude"] and e["longitude"]]
    for e in estacoes:
        e["lat"], e["lon"] = float(e["latitude"]), float(e["longitude"])

    # 1 e 2. Estações candidatas de cada município (calculado uma vez por município).
    candidatas_por_municipio = {}
    sem_coordenada = Counter()
    for ev in eventos:
        cod = ev["cod_ibge"]
        if cod in candidatas_por_municipio:
            continue
        if cod not in coordenadas:
            candidatas_por_municipio[cod] = None
            continue
        lat, lon = coordenadas[cod]
        perto = sorted((distancia_km(lat, lon, e["lat"], e["lon"]), e["codigo"], e["estacao"]) for e in estacoes)
        candidatas_por_municipio[cod] = [c for c in perto if c[0] <= RAIO_KM]

    # Só lemos do inmet_diario.csv os dias que podem ser usados (economiza memória: o arquivo tem 1,7 mi de linhas).
    necessarios = set()
    for ev in eventos:
        candidatas = candidatas_por_municipio.get(ev["cod_ibge"])
        if not candidatas:
            continue
        d = date.fromisoformat(ev["data"])
        for _, codigo, _ in candidatas:
            for k in (-1, 0, 1):
                necessarios.add((codigo, (d + timedelta(days=k)).isoformat()))

    medicoes = {}
    with open(DIARIO, encoding="utf-8", newline="") as f:
        for r in csv.DictReader(f):
            chave = (r["codigo"], r["data"])
            if chave in necessarios:
                medicoes[chave] = (float(r["chuva_mm"]) if r["chuva_mm"] else None,
                                   float(r["rajada_max_ms"]) if r["rajada_max_ms"] else None)

    # 3 e 4. Escolhe a estação e calcula as variáveis de clima.
    motivos = Counter()
    nao_mais_proxima = 0
    saida = []
    for ev in eventos:
        cod = ev["cod_ibge"]
        candidatas = candidatas_por_municipio.get(cod)
        if candidatas is None:
            motivos["sem coordenada do município"] += 1
            sem_coordenada[f"{ev['municipio']}/{ev['uf']} ({cod})"] += 1
            continue
        if not candidatas:
            motivos["sem estação a até 50 km"] += 1
            continue
        d = date.fromisoformat(ev["data"])
        dias = [(d + timedelta(days=k)).isoformat() for k in (-1, 0, 1)]
        escolhida = None
        for posicao, (dist, codigo, nome) in enumerate(candidatas):
            valores = [medicoes.get((codigo, dia)) for dia in dias]
            if any(v is None or v[0] is None for v in valores):
                continue  # falta chuva em algum dos 3 dias
            rajadas = [v[1] for v in valores if v[1] is not None]
            if not rajadas:
                continue
            escolhida = (posicao, dist, codigo, nome, valores, rajadas)
            break
        if escolhida is None:
            motivos["estação perto, mas sem medição nos 3 dias"] += 1
            continue
        posicao, dist, codigo, nome, valores, rajadas = escolhida
        if posicao > 0:
            nao_mais_proxima += 1
        casas = int(ev["casas_danificadas"]) + int(ev["casas_destruidas"])
        lat, lon = coordenadas[cod]
        saida.append({**ev, "casas": casas, "populacao": populacao.get(cod, ""),
                      "latitude": lat, "longitude": lon, "estacao_codigo": codigo, "estacao_nome": nome,
                      "distancia_km": f"{dist:.1f}", "chuva_dia": f"{valores[1][0]:.1f}",
                      "chuva_3d": f"{sum(v[0] for v in valores):.1f}", "rajada_max": f"{max(rajadas):.1f}"})

    colunas = list(eventos[0].keys()) + ["casas", "populacao", "latitude", "longitude", "estacao_codigo",
                                         "estacao_nome", "distancia_km", "chuva_dia", "chuva_3d", "rajada_max"]
    with open(SAIDA, "w", newline="", encoding="utf-8") as f:
        escritor = csv.DictWriter(f, fieldnames=colunas)
        escritor.writeheader()
        escritor.writerows(saida)

    print(f"Eventos lidos: {len(eventos)}")
    print(f"Ficaram de fora: {dict(motivos)}")
    if sem_coordenada:
        print(f"  Municípios sem coordenada: {dict(sem_coordenada.most_common(10))}")
    print(f"Eventos com clima: {len(saida)} -> {SAIDA}")
    print(f"  usaram uma estação que não era a mais próxima (a mais próxima estava sem dado): {nao_mais_proxima}")
    print(f"Por ano: {dict(sorted(Counter(r['data'][:4] for r in saida).items()))}")
    print(f"Por tipo: {dict(Counter(r['tipo'] for r in saida).most_common())}")
    print(f"Por região: {dict(Counter(r['regiao'] for r in saida).most_common())}")
    distancias = sorted(float(r["distancia_km"]) for r in saida)
    if distancias:
        print(f"Distância até a estação: mediana {distancias[len(distancias) // 2]:.1f} km")

    for r in saida:
        if r["municipio"] == "Pelotas":
            print(f"Pelotas {r['data']} {r['tipo']}: estação {r['estacao_codigo']} a {r['distancia_km']} km, "
                  f"chuva_dia {r['chuva_dia']}, chuva_3d {r['chuva_3d']}, rajada {r['rajada_max']} m/s, casas {r['casas']}")


if __name__ == "__main__":
    main()
