"""
Liga as compras emergenciais das prefeituras do RS (LicitaCon) aos desastres do Atlas e
calcula quantas TELHAS foram compradas por CASA atingida. É a primeira taxa de material
baseada em compras reais (hoje o sistema usa uma estimativa: 40 telhas por casa).

Entradas: dados/gerados/itens_licitacon.csv        (extrair_itens_licitacon.py)
          dados/gerados/eventos_brasil_com_danos.csv (gerar_csv_eventos.py)
Saída:    dados/gerados/eventos_x_compras.csv        um evento por linha, com o que foi comprado

Regras:
  1. Só prefeituras: órgão começa com "PM DE"; o município é o resto do nome.
  2. Tira serviços (a descrição do item fala em TELHADO, CONSERTO, SERVIÇO, MÃO DE OBRA,
     CONTRATAÇÃO, EXECUÇÃO, INSTALAÇÃO, REFORMA, CARPINT, LOCAÇÃO, MONTAGEM ou RECUPERAÇÃO):
     queremos material comprado, não obra contratada.
  3. Cada compra (licitação) é ligada a UM evento: o mais recente do Atlas no mesmo município
     do RS, ocorrido até 90 dias ANTES da abertura da compra. Assim a mesma compra nunca é
     contada para dois eventos.
  4. Por evento: telhas (unidade UN), lonas (UN, RL ou PC), valor total homologado,
     valor total estimado e nº de compras. (O homologado quase nunca vem preenchido antes de 2024.)

Taxa de telhas por casa: só eventos com pelo menos 20 casas e 10 telhas (abaixo disso a
divisão fica dominada por ruído). Mostramos a mediana, que não é puxada por casos extremos.

Como rodar (na raiz do projeto):
  python scripts/cruzar_eventos_compras.py
"""

import csv
import sys
from bisect import bisect_right
from collections import Counter, defaultdict
from datetime import date, timedelta
from pathlib import Path
from statistics import median

sys.path.insert(0, str(Path(__file__).resolve().parent))
from leitor_xlsx import sem_acento  # noqa: E402

ITENS = Path("dados/gerados/itens_licitacon.csv")
EVENTOS = Path("dados/gerados/eventos_brasil_com_danos.csv")
SAIDA = Path("dados/gerados/eventos_x_compras.csv")

JANELA_DIAS = 90
MIN_CASAS = 20
MIN_TELHAS = 10
PALAVRAS_SERVICO = ["TELHADO", "CONSERTO", "SERVICO", "MAO DE OBRA", "CONTRATACAO", "EXECUCAO",
                    "INSTALACAO", "REFORMA", "CARPINT", "LOCACAO", "MONTAGEM", "RECUPERACAO"]
UNIDADES_TELHA = {"UN"}
UNIDADES_LONA = {"UN", "RL", "PC"}

# Valores calculados antes pela equipe com 2021+2023+2024 (mediana de telhas por casa).
ESPERADO_SUBCONJUNTO = {"geral": 5.0, "vendaval": 4.5, "chuva_intensa": 2.3, "granizo": 13.0}
ANOS_SUBCONJUNTO = {2021, 2023, 2024}


def nome_municipio(texto: str) -> str:
    """Normaliza para comparar nomes: sem acento, maiúsculo, sem apóstrofo e hífen.
    "Sant'Ana do Livramento" e "SANTANA DO LIVRAMENTO" viram o mesmo texto."""
    t = sem_acento(texto).replace("'", "").replace("`", "").replace("-", " ")
    return " ".join(t.split())


def numero(texto: str) -> float:
    try:
        return float(texto) if texto and texto.strip() else 0.0
    except ValueError:
        return 0.0


def eh_servico(texto: str) -> bool:
    t = sem_acento(texto)
    return any(p in t for p in PALAVRAS_SERVICO)


def ler_eventos_rs():
    """Município normalizado -> lista de eventos (ordenada por data)."""
    por_municipio = defaultdict(list)
    with open(EVENTOS, encoding="utf-8", newline="") as f:
        for e in csv.DictReader(f):
            if e["uf"] != "RS":
                continue
            e["data_obj"] = date.fromisoformat(e["data"])
            e["casas"] = int(e["casas_danificadas"]) + int(e["casas_destruidas"])
            por_municipio[nome_municipio(e["municipio"])].append(e)
    for lista in por_municipio.values():
        lista.sort(key=lambda e: e["data_obj"])
    return por_municipio


def ler_compras(filtrar_servico_no_objeto: bool):
    """Agrupa os itens por compra (licitação). Devolve (compras, estatísticas)."""
    compras = {}
    stats = Counter()
    unidades = defaultdict(Counter)
    with open(ITENS, encoding="utf-8", newline="") as f:
        for item in csv.DictReader(f):
            stats["itens"] += 1
            orgao = sem_acento(item["orgao"])
            if not orgao.startswith("PM DE "):
                stats["fora: não é prefeitura"] += 1
                continue
            if eh_servico(item["ds_item"]) or (filtrar_servico_no_objeto and eh_servico(item["objeto"])):
                stats["fora: serviço"] += 1
                continue
            if not item["data_abertura"]:
                stats["fora: sem data de abertura"] += 1
                continue
            chave = (item["cd_orgao"], item["nr_licitacao"], item["ano_licitacao"], item["modalidade"])
            compra = compras.setdefault(chave, {
                "municipio": nome_municipio(item["orgao"][item["orgao"].upper().find("PM DE ") + 6:]),
                "data": date.fromisoformat(item["data_abertura"][:10]),
                "ano_arquivo": int(item["ano_arquivo"]),
                "telhas": 0.0, "lonas": 0.0, "valor": 0.0, "valor_estimado": 0.0,
            })
            unidade = item["unidade"].strip().upper()
            unidades[item["material"]][unidade] += 1
            if item["material"] == "telha" and unidade in UNIDADES_TELHA:
                compra["telhas"] += numero(item["quantidade"])
            if item["material"] == "lona" and unidade in UNIDADES_LONA:
                compra["lonas"] += numero(item["quantidade"])
            # O valor homologado (o que foi de fato contratado) quase nunca vem preenchido antes de 2024
            # (~2% dos itens); o estimado vem em > 97%. Guardamos os dois.
            compra["valor"] += numero(item["vl_total_homologado"])
            compra["valor_estimado"] += numero(item["vl_total_estimado"])
            stats["itens usados"] += 1
    return compras, stats, unidades


def ligar(compras: dict, eventos_rs: dict, anos=None):
    """Liga cada compra ao evento mais recente do mesmo município nos 90 dias anteriores."""
    por_evento = {}
    sem_evento = Counter()
    for compra in compras.values():
        if anos is not None and compra["ano_arquivo"] not in anos:
            continue
        lista = eventos_rs.get(compra["municipio"])
        if not lista:
            sem_evento["município sem evento no Atlas"] += 1
            continue
        datas = [e["data_obj"] for e in lista]
        pos = bisect_right(datas, compra["data"]) - 1   # último evento com data <= abertura
        if pos < 0 or (compra["data"] - lista[pos]["data_obj"]) > timedelta(days=JANELA_DIAS):
            sem_evento["sem evento nos 90 dias anteriores"] += 1
            continue
        evento = lista[pos]
        chave = (evento["municipio"], evento["data"], evento["tipo"])
        agregado = por_evento.setdefault(chave, {"evento": evento, "telhas": 0.0, "lonas": 0.0,
                                                 "valor": 0.0, "valor_estimado": 0.0, "n_compras": 0})
        agregado["telhas"] += compra["telhas"]
        agregado["lonas"] += compra["lonas"]
        agregado["valor"] += compra["valor"]
        agregado["valor_estimado"] += compra["valor_estimado"]
        agregado["n_compras"] += 1
    return por_evento, sem_evento


def taxas(por_evento: dict):
    """Mediana de telhas por casa, geral e por tipo, nos eventos com casas e telhas suficientes."""
    por_tipo = defaultdict(list)
    for a in por_evento.values():
        casas = a["evento"]["casas"]
        if casas >= MIN_CASAS and a["telhas"] >= MIN_TELHAS:
            taxa = a["telhas"] / casas
            por_tipo["geral"].append(taxa)
            por_tipo[a["evento"]["tipo"]].append(taxa)
    return {tipo: (round(median(v), 1), len(v)) for tipo, v in sorted(por_tipo.items(), key=lambda x: -len(x[1]))}


def mostrar_taxas(titulo: str, resultado: dict, esperado=None):
    print(f"\n{titulo}")
    for tipo, (mediana, n) in resultado.items():
        extra = f"   (esperado ≈ {esperado[tipo]})" if esperado and tipo in esperado else ""
        print(f"  {tipo:14} mediana {mediana:6.1f} telhas/casa  ({n} eventos){extra}")


def main():
    eventos_rs = ler_eventos_rs()
    compras, stats, unidades = ler_compras(filtrar_servico_no_objeto=False)
    print(f"Itens: {dict(stats)}")
    print(f"Compras (licitações) de prefeituras com material: {len(compras)}")
    print(f"Unidades da telha: {dict(unidades['telha'].most_common(8))}")
    print(f"Unidades da lona:  {dict(unidades['lona'].most_common(8))}")

    por_evento, sem_evento = ligar(compras, eventos_rs)
    print(f"Compras ligadas a eventos: {sum(a['n_compras'] for a in por_evento.values())}; "
          f"não ligadas: {dict(sem_evento)}")
    print(f"Eventos com compra: {len(por_evento)}")

    with open(SAIDA, "w", newline="", encoding="utf-8") as f:
        escritor = csv.writer(f)
        escritor.writerow(["municipio", "data", "tipo", "casas", "desalojados", "desabrigados",
                           "telhas_un", "lonas", "valor_total", "valor_estimado", "n_compras"])
        for a in sorted(por_evento.values(), key=lambda a: (a["evento"]["data"], a["evento"]["municipio"])):
            e = a["evento"]
            escritor.writerow([e["municipio"], e["data"], e["tipo"], e["casas"], e["desalojados"],
                               e["desabrigados"], round(a["telhas"]), round(a["lonas"]),
                               f"{a['valor']:.2f}", f"{a['valor_estimado']:.2f}", a["n_compras"]])
    print(f"Gravado: {SAIDA}")

    subconjunto, _ = ligar(compras, eventos_rs, ANOS_SUBCONJUNTO)
    resultado_sub = taxas(subconjunto)
    mostrar_taxas("Telhas por casa, só 2021+2023+2024 (para comparar com o cálculo anterior):",
                  resultado_sub, ESPERADO_SUBCONJUNTO)
    mostrar_taxas("Telhas por casa, todos os anos:", taxas(por_evento))

    # Se o subconjunto não bater, mostra a variante com o filtro de serviço também no objeto,
    # para a equipe decidir (o script não troca a regra sozinho).
    geral = resultado_sub.get("geral", (0, 0))[0]
    if abs(geral - ESPERADO_SUBCONJUNTO["geral"]) > 0.5:
        compras_obj, _, _ = ler_compras(filtrar_servico_no_objeto=True)
        sub_obj, _ = ligar(compras_obj, eventos_rs, ANOS_SUBCONJUNTO)
        mostrar_taxas("VARIANTE (serviço filtrado também no objeto), 2021+2023+2024:",
                      taxas(sub_obj), ESPERADO_SUBCONJUNTO)


if __name__ == "__main__":
    main()
