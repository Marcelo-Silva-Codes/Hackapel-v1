"""
Geometria simples para mapas, só com a biblioteca padrão do Python:
  - ponto dentro de polígono (com buracos), pelo método do "raio";
  - leitura de polígonos e pontos de arquivos KML;
  - distância entre dois pontos (haversine).

Método do raio (ray casting): a partir do ponto, traça-se uma linha horizontal para a direita e
conta-se quantas vezes ela cruza a borda do polígono. Número ímpar = dentro; par = fora.
Um polígono com buraco (ex.: uma ilha seca dentro da área baixa) está dentro se estiver dentro do
contorno externo e FORA de todos os buracos.

Para ficar rápido com polígonos de milhares de vértices e 165 mil pontos:
  1. prefiltro por retângulo envolvente (bounding box): se o ponto está fora do retângulo, está fora;
  2. índice por faixas horizontais: cada anel guarda, para cada faixa de latitude, só as arestas
     que passam por ela. O raio do ponto só precisa testar as arestas da sua faixa.
"""

import math
import re
import xml.etree.ElementTree as ET

KML = "{http://www.opengis.net/kml/2.2}"
RAIO_TERRA_KM = 6371.0


def distancia_km(lat1, lon1, lat2, lon2):
    """Haversine: distância em km entre dois pontos na superfície da Terra."""
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp, dl = p2 - p1, math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * RAIO_TERRA_KM * math.asin(math.sqrt(a))


class Anel:
    """Um contorno fechado (lista de (x, y) = (longitude, latitude)), com índice por faixas."""

    FAIXAS = 64

    def __init__(self, pontos):
        if pontos[0] != pontos[-1]:
            pontos = pontos + [pontos[0]]
        self.pontos = pontos
        xs = [p[0] for p in pontos]
        ys = [p[1] for p in pontos]
        self.xmin, self.xmax, self.ymin, self.ymax = min(xs), max(xs), min(ys), max(ys)
        self.altura = (self.ymax - self.ymin) / self.FAIXAS or 1e-12
        self.faixas = [[] for _ in range(self.FAIXAS)]
        for (x1, y1), (x2, y2) in zip(pontos, pontos[1:]):
            if y1 == y2:
                continue  # aresta horizontal nunca cruza um raio horizontal
            f1, f2 = self._faixa(min(y1, y2)), self._faixa(max(y1, y2))
            for f in range(f1, f2 + 1):
                self.faixas[f].append((x1, y1, x2, y2))

    def _faixa(self, y):
        return min(self.FAIXAS - 1, max(0, int((y - self.ymin) / self.altura)))

    def contem(self, x, y):
        if not (self.xmin <= x <= self.xmax and self.ymin <= y <= self.ymax):
            return False
        dentro = False
        for x1, y1, x2, y2 in self.faixas[self._faixa(y)]:
            # A aresta cruza a linha horizontal do ponto? (regra meio-aberta evita contar vértice 2x)
            if (y1 > y) != (y2 > y):
                x_cruzamento = x1 + (y - y1) * (x2 - x1) / (y2 - y1)
                if x_cruzamento > x:
                    dentro = not dentro
        return dentro


class Poligono:
    """Contorno externo + buracos."""

    def __init__(self, externo, buracos=()):
        self.externo = Anel(externo)
        self.buracos = [Anel(b) for b in buracos]

    def contem(self, x, y):
        return self.externo.contem(x, y) and not any(b.contem(x, y) for b in self.buracos)

    def centroide(self):
        """Centro de área do contorno externo (fórmula do polígono), em (lon, lat)."""
        p = self.externo.pontos
        a = cx = cy = 0.0
        for (x1, y1), (x2, y2) in zip(p, p[1:]):
            c = x1 * y2 - x2 * y1
            a += c
            cx += (x1 + x2) * c
            cy += (y1 + y2) * c
        if a == 0:
            return sum(q[0] for q in p) / len(p), sum(q[1] for q in p) / len(p)
        return cx / (3 * a), cy / (3 * a)


def _coordenadas(texto):
    pontos = []
    for trio in texto.split():
        partes = trio.split(",")
        pontos.append((float(partes[0]), float(partes[1])))
    return pontos


def _propriedades(placemark):
    """Junta SimpleData, Data e os pares "CHAVE valor <br>" da descrição num dicionário."""
    props = {}
    for sd in placemark.iter(KML + "SimpleData"):
        props[sd.get("name")] = (sd.text or "").strip()
    for d in placemark.iter(KML + "Data"):
        v = d.find(KML + "value")
        props.setdefault(d.get("name"), (v.text or "").strip() if v is not None else "")
    nome = placemark.find(KML + "name")
    if nome is not None and nome.text:
        props.setdefault("name", nome.text.strip())
    desc = placemark.find(KML + "description")
    if desc is not None and desc.text:
        for linha in re.split(r"<br\s*/?>", desc.text):
            m = re.match(r"\s*([A-Z_][A-Z0-9_]*)\s+(.+?)\s*$", linha)
            if m:
                props.setdefault(m.group(1), m.group(2))
    return props


def ler_poligonos_kml(caminho):
    """Lista de (propriedades, [Poligono, ...]) — um item por Placemark (MultiGeometry vira vários polígonos)."""
    raiz = ET.parse(caminho).getroot()
    itens = []
    for pm in raiz.iter(KML + "Placemark"):
        poligonos = []
        for pol in pm.iter(KML + "Polygon"):
            ext = pol.find(f"{KML}outerBoundaryIs/{KML}LinearRing/{KML}coordinates")
            buracos = [_coordenadas(c.text) for c in pol.findall(f"{KML}innerBoundaryIs/{KML}LinearRing/{KML}coordinates")]
            poligonos.append(Poligono(_coordenadas(ext.text), buracos))
        if poligonos:
            itens.append((_propriedades(pm), poligonos))
    return itens


def ler_pontos_kml(caminho):
    """Lista de (propriedades, lon, lat) — um item por Placemark com Point."""
    raiz = ET.parse(caminho).getroot()
    itens = []
    for pm in raiz.iter(KML + "Placemark"):
        c = pm.find(f".//{KML}Point/{KML}coordinates")
        if c is not None:
            lon, lat = _coordenadas(c.text)[0]
            itens.append((_propriedades(pm), lon, lat))
    return itens
