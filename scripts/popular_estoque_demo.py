"""
MOCK: popula o back de estoque (estoque-api, porta 8081) com um ESTOQUE SIMULADO para a demonstração.

Por quê: a Defesa Civil de Pelotas não tem estoque cadastrado. Sem estoque, o plano mostra tudo como
"falta comprar" e a demo não mostra o cruzamento previsão x estoque. Decisão do Lucas (13/12/2026):
gerar um estoque simulado, marcado como tal. Registrado em docs/pendencias.md. Trocar pelo estoque
real assim que existir.

Como os números são escolhidos (regras simples, para dar para explicar à banca):
  - quantidades vêm da PRÓPRIA previsão (POST /api/previsao/antecipada na porta 8080);
  - estoque mínimo = necessário no nível AMARELO (estar pronto para um evento moderado);
  - abrigo:  saldo = 120% do necessário no LARANJA  -> aparece "Coberto" no plano;
  - famílias: saldo = 50% do necessário no LARANJA  -> aparece "Falta comprar";
  - fralda e kit de higiene: saldo = 80% do mínimo  -> abaixo do mínimo, gera aviso de estoque baixo.

O nome no estoque é o código da previsão (ex.: CESTA_BASICA): assim o cruzamento sempre casa.
Rodar de novo atualiza os mesmos materiais (POST /api/materiais com o mesmo nome atualiza), mas os
itens abaixo do mínimo geram um aviso novo a cada vez (regra do back de estoque).

Como rodar (com a previsão e o estoque no ar):
  python scripts/popular_estoque_demo.py
"""

import json
import math
import urllib.request

PREVISAO = "http://localhost:8080/api/previsao/antecipada"
ESTOQUE = "http://localhost:8081/api/materiais"

FATOR_ABRIGO = 1.2          # abrigo coberto no laranja
FATOR_FAMILIAS = 0.5        # famílias com falta no laranja
ABAIXO_DO_MINIMO = {"fralda": 0.8, "kit_higiene": 0.8}  # fração do mínimo


def post(url, corpo):
    req = urllib.request.Request(url, data=json.dumps(corpo).encode("utf-8"), method="POST",
                                 headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.loads(r.read().decode("utf-8"))


def por_material(nivel):
    """material -> (quantidade, unidade, lista) de um nível da previsão."""
    itens = {}
    for lista, chave in (("abrigo", "abrigo"), ("familias", "familiasAtingidas")):
        for m in nivel[chave]["materiais"]:
            itens[m["material"]] = (m["quantidade"], m["unidade"], lista)
    return itens


def main():
    plano = post(PREVISAO, {"tipo": "enchente", "data": "2026-12-15", "avisoInmet": "laranja"})
    niveis = {n["cor"]: n for n in plano["niveis"]}
    amarelo = por_material(niveis["amarelo"])
    laranja = por_material(niveis["laranja"])

    print(f"{'material':20} {'unid':4} {'saldo':>8} {'mínimo':>8}  situação no laranja")
    for material, (necessario, unidade, lista) in laranja.items():
        minimo = amarelo.get(material, (0, unidade, lista))[0]
        if material in ABAIXO_DO_MINIMO:
            saldo = math.floor(minimo * ABAIXO_DO_MINIMO[material])
        elif lista == "abrigo":
            saldo = math.ceil(necessario * FATOR_ABRIGO)
        else:
            saldo = math.ceil(necessario * FATOR_FAMILIAS)
        post(ESTOQUE, {"nome": material.upper(), "unidade": unidade,
                       "quantidadeAtual": saldo, "estoqueMinimo": minimo})
        situacao = "coberto" if saldo >= necessario else f"falta {necessario - saldo}"
        baixo = " (abaixo do mínimo: aviso)" if saldo <= minimo else ""
        print(f"{material:20} {unidade:4} {saldo:>8} {minimo:>8}  {situacao}{baixo}")
    print(f"\n{len(laranja)} materiais cadastrados em {ESTOQUE} (ESTOQUE SIMULADO).")


if __name__ == "__main__":
    main()
