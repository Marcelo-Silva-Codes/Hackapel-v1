"""
Conta os domicílios de Pelotas (Censo 2022 / CNEFE) no total, na área de risco e na
área alagada em 2024, a partir das 3 planilhas do kit do evento:

  dados/pelotas/residenciais_totais_Pelotas_IBGE_2022.xlsx  -> todos os endereços
  dados/pelotas/residencias_areas_risco_v07052024.xlsx      -> endereços em área de risco
  dados/pelotas/residencias_areas_alagadas.xlsx             -> endereços na mancha de 2024

Regra de contagem:
  - só linhas com COD_ESPECI = "Domicílio particular" (as planilhas também têm comércio,
    escolas, igrejas etc.; para comprar telha e lona interessam as moradias);
  - cada COD_UNICO_ conta uma vez só (há endereços repetidos entre as linhas).

Gera dados/gerados/pelotas_domicilios.csv (total, area_risco, area_alagada_2024), pequeno,
para o sistema não precisar ler os xlsx ao subir.

Como rodar (na raiz do projeto):
  python scripts/gerar_csv_pelotas.py
"""

import csv
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from leitor_xlsx import abas, cabecalho_da_aba, linhas_da_aba, sem_acento  # noqa: E402

PASTA = Path("dados/pelotas")
SAIDA = Path("dados/gerados/pelotas_domicilios.csv")

PLANILHAS = {
    "total": PASTA / "residenciais_totais_Pelotas_IBGE_2022.xlsx",
    "area_risco": PASTA / "residencias_areas_risco_v07052024.xlsx",
    "area_alagada_2024": PASTA / "residencias_areas_alagadas.xlsx",
}

# Valores conferidos pela equipe; se a contagem der diferente, o script avisa.
ESPERADO = {"total": 165896, "area_risco": 29651, "area_alagada_2024": 10680}

ESPECIE_DOMICILIO = sem_acento("Domicílio particular")


def aba_com_enderecos(caminho: Path) -> str:
    """Escolhe a aba que tem as colunas COD_UNICO_ e COD_ESPECI (uma planilha tem 2 abas)."""
    todas = list(abas(str(caminho)))
    for nome in todas:
        cabecalho = cabecalho_da_aba(str(caminho), nome)
        if "COD_UNICO_" in cabecalho and "COD_ESPECI" in cabecalho:
            if len(todas) > 1:
                print(f"  {caminho.name}: abas {todas}; usando '{nome}'")
            return nome
    raise SystemExit(f"Nenhuma aba de {caminho} tem COD_UNICO_ e COD_ESPECI.")


def contar(caminho: Path):
    """Devolve (linhas lidas, domicílios únicos, contagem por espécie)."""
    aba = aba_com_enderecos(caminho)
    linhas = 0
    especies = Counter()
    domicilios = set()
    for linha in linhas_da_aba(str(caminho), aba):
        linhas += 1
        especie = sem_acento(linha.get("COD_ESPECI", ""))
        especies[especie] += 1
        if especie == ESPECIE_DOMICILIO:
            domicilios.add(linha.get("COD_UNICO_", "").strip())
    domicilios.discard("")  # sem código não dá para garantir que é único
    return linhas, len(domicilios), especies


def main():
    resultado = {}
    divergencias = []
    for chave, caminho in PLANILHAS.items():
        linhas, unicos, especies = contar(caminho)
        resultado[chave] = unicos
        print(f"{chave:18} {caminho.name}: {linhas} linhas, {unicos} domicílios particulares únicos "
              f"(esperado {ESPERADO[chave]})")
        print(f"{'':18} espécies: {dict(especies.most_common(6))}")
        if unicos != ESPERADO[chave]:
            divergencias.append(chave)

    SAIDA.parent.mkdir(parents=True, exist_ok=True)
    with open(SAIDA, "w", newline="", encoding="utf-8") as f:
        escritor = csv.writer(f)
        escritor.writerow(list(resultado))
        escritor.writerow(list(resultado.values()))
    print(f"Gravado: {SAIDA}")

    if divergencias:
        print(f"ATENÇÃO: contagem diferente do esperado em {divergencias}. Conferir antes de usar.")
        sys.exit(1)


if __name__ == "__main__":
    main()
