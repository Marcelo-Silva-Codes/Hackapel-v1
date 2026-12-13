import { describe, expect, it } from "vitest";

import {
  CATALOGO,
  NIVEIS,
  cruzarPrevisaoComEstoque,
  estoqueBaixo,
  interpretarPlano,
  montarSugestoesDeCompra,
  montarPedidoPrevisao,
  normalizarNome,
  planoLocal,
} from "@/lib/supri/dominio";

describe("níveis de resposta", () => {
  it("têm as casas e pessoas definidas para cada um dos 5 níveis", () => {
    expect(NIVEIS.map((n) => [n.id, n.casas, n.pessoas])).toEqual([
      ["verde", 0, 0],
      ["amarelo", 2480, 159],
      ["laranja", 5861, 375],
      ["vermelho", 10680, 683],
      ["roxo", 38166, 2441],
    ]);
  });

  it("geram plano local com os 18 materiais divididos em abrigo e famílias", () => {
    const plano = planoLocal("laranja");
    expect(plano.nivelMaisProvavel).toBe("laranja");
    expect(plano.niveis.map((x) => x.id)).toEqual(NIVEIS.map((x) => x.id));
    for (const nivel of plano.niveis.slice(1)) {
      expect([...nivel.abrigo, ...nivel.familias].map((i) => i.material)).toEqual(
        CATALOGO.map((m) => m.chave),
      );
    }
    // Verde: nada a comprar.
    expect(plano.niveis[0]!.abrigo).toEqual([]);
    expect(plano.niveis[0]!.familias).toEqual([]);
  });

  it("usam os mesmos números do servidor quando a API não responde", () => {
    const plano = planoLocal("vermelho");
    const qtd = (nivel: number, material: string) => {
      const x = plano.niveis[nivel]!;
      return [...x.abrigo, ...x.familias].find((i) => i.material === material)?.quantidade;
    };
    expect(qtd(1, "colchao")).toBe(159);
    expect(qtd(2, "cesta_basica")).toBe(4391);
    expect(qtd(3, "lanche")).toBe(20490);
    expect(qtd(3, "fralda")).toBe(1812);
    expect(qtd(4, "travesseiro")).toBe(7148);
  });
});

describe("cruzamento previsão x estoque", () => {
  it("normaliza nomes com trim e maiúsculas", () => {
    expect(normalizarNome("  colchao ")).toBe("COLCHAO");
  });

  it("casa o nome digitado no estoque com o código da previsão (acento, espaço, maiúscula)", () => {
    expect(normalizarNome("Cesta básica")).toBe("CESTA_BASICA");
    expect(normalizarNome("CESTA BÁSICA")).toBe("CESTA_BASICA");
    expect(normalizarNome("cesta_basica")).toBe("CESTA_BASICA");
    expect(normalizarNome("Gás GLP 13 kg")).toBe("GAS_GLP_13_KG");
  });

  it("calcula quanto falta comprar e nunca fica negativo", () => {
    const linhas = cruzarPrevisaoComEstoque(
      [
        { material: "colchao", quantidade: 159 },
        { material: "cobertor", quantidade: 100 },
        { material: "fralda", quantidade: 50 },
      ],
      [
        { id: "1", nome: " Colchao ", unidade: "un", quantidadeAtual: 120, estoqueMinimo: 10 },
        { id: "2", nome: "COBERTOR", unidade: "un", quantidadeAtual: 300, estoqueMinimo: 10 },
      ],
    );
    expect(linhas.map((l) => [l.saldo, l.falta, l.cadastrado])).toEqual([
      [120, 39, true],
      [300, 0, true],
      [0, 50, false],
    ]);
  });
});

describe("estoque mínimo", () => {
  it("destaca quando a quantidade atual é menor ou igual ao mínimo", () => {
    expect(estoqueBaixo({ quantidadeAtual: 10, estoqueMinimo: 10 })).toBe(true);
    expect(estoqueBaixo({ quantidadeAtual: 9, estoqueMinimo: 10 })).toBe(true);
    expect(estoqueBaixo({ quantidadeAtual: 11, estoqueMinimo: 10 })).toBe(false);
  });
});

describe("leitura da previsão do servidor", () => {
  // Trecho real da resposta de POST /api/previsao/antecipada (laranja + São Gonçalo a 3,10 m).
  const resposta = {
    municipio: "Pelotas",
    avisoInmet: "laranja",
    nivelSaoGoncaloM: 3.1,
    nivelMaisProvavel: 4,
    niveis: [
      {
        nivel: 3,
        cor: "laranja",
        cenario: "Abaixo de 4 m, fora do dique (dique segura)",
        casas: 5861,
        pessoasEmAbrigos: 375,
        abrigo: {
          baseadoEmEventos: 1,
          materiais: [
            { categoria: "dormitorio", material: "colchao", quantidade: 375, unidade: "UN" },
          ],
        },
        familiasAtingidas: {
          baseadoEmEventos: 0,
          materiais: [
            { categoria: "alimentacao", material: "agua_mineral", quantidade: 87820, unidade: "L" },
          ],
        },
      },
    ],
  };

  it("lê os níveis com as duas listas e o nível mais provável", () => {
    const plano = interpretarPlano(resposta);
    expect(plano?.nivelMaisProvavel).toBe("vermelho"); // 4 = vermelho (subiu pela régua)
    expect(plano?.niveis).toEqual([
      {
        id: "laranja",
        casas: 5861,
        pessoasEmAbrigos: 375,
        cenario: "Abaixo de 4 m, fora do dique (dique segura)",
        abrigo: [{ material: "colchao", quantidade: 375, unidade: "UN" }],
        familias: [{ material: "agua_mineral", quantidade: 87820, unidade: "L" }],
      },
    ]);
  });

  it("lê a previsão pelo nível da água (bloco principal)", () => {
    const plano = interpretarPlano({
      ...resposta,
      previsao: {
        base: "sao_goncalo",
        nivelAguaM: 2.6,
        casas: 5563,
        casasMin: 5340,
        casasMax: 5681,
        pessoasAtingidas: 13797,
        pessoasEmAbrigos: 356,
        familias: 4168,
        pessoasForaDeCasa: 1042,
        diasAtendimento: 20,
        nivelEquivalente: 3,
        abrigo: { materiais: [{ material: "colchao", quantidade: 356, unidade: "UN" }] },
        familiasAtingidas: {
          materiais: [{ material: "cesta_basica", quantidade: 8336, unidade: "UN" }],
        },
      },
    });
    expect(plano?.previsao).toMatchObject({
      base: "sao_goncalo",
      casas: 5563,
      familiasAtendidas: 4168,
      dias: 20,
      nivelEquivalente: "laranja",
      abrigo: [{ material: "colchao", quantidade: 356, unidade: "UN" }],
    });
    // Sem o bloco (ou com a API fora do ar), não há previsão: a tela mostra os níveis.
    expect(interpretarPlano(resposta)?.previsao).toBeNull();
  });

  it("recusa respostas em outro formato", () => {
    expect(interpretarPlano([{ material: "colchao", quantidade: 5 }])).toBeNull();
    expect(interpretarPlano({ nada: "aqui" })).toBeNull();
  });

  it("mostra a unidade da previsão (água em litros) mesmo com o estoque em outra unidade", () => {
    const [linha] = cruzarPrevisaoComEstoque(
      [{ material: "agua_mineral", quantidade: 100, unidade: "L" }],
      [{ id: "1", nome: "AGUA_MINERAL", unidade: "UN", quantidadeAtual: 30, estoqueMinimo: 0 }],
    );
    expect(linha?.unidade).toBe("L");
    expect(linha?.falta).toBe(70);
  });
});

describe("pedido da previsão antecipada", () => {
  it("envia exatamente os campos preenchidos pelo gestor no formulário", () => {
    expect(
      montarPedidoPrevisao({
        data: "2026-12-15",
        aviso: "amarelo",
        nivelSaoGoncaloM: 2.1,
        nivelLagoaM: 1.8,
        chuvaPrevistaMm: 75,
      }),
    ).toEqual({
      tipo: "enchente",
      data: "2026-12-15",
      avisoInmet: "amarelo",
      nivelSaoGoncaloM: 2.1,
      nivelLagoaM: 1.8,
      chuvaPrevistaMm: 75,
    });
  });
});

describe("avisos de compra a partir da previsão", () => {
  it("sugere a falta do nível e a faixa do nível abaixo ao nível acima", () => {
    const plano = planoLocal("laranja");
    const estoque = [
      { id: "1", nome: "Cesta básica", unidade: "UN", quantidadeAtual: 1000, estoqueMinimo: 0 },
      // Colchão com saldo suficiente no laranja (375): não vira aviso.
      { id: "2", nome: "COLCHAO", unidade: "UN", quantidadeAtual: 400, estoqueMinimo: 0 },
    ];
    const sugestoes = montarSugestoesDeCompra(plano, "laranja", estoque, "2026-12-15");
    const cesta = sugestoes.find((s) => s.material === "CESTA_BASICA");
    // Laranja: 4.391 cestas − 1.000 em estoque = 3.391. Amarelo: 1.858 − 1.000 = 858. Vermelho: 8.000 − 1.000 = 7.000.
    expect(cesta).toMatchObject({ quantidadeSugerida: 3391, faixaMinima: 858, faixaMaxima: 7000 });
    expect(cesta?.mensagem).toContain("15/12/2026");
    expect(sugestoes.some((s) => s.material === "COLCHAO")).toBe(false);
    // 18 materiais, 1 coberto (colchão) -> 17 avisos.
    expect(sugestoes).toHaveLength(17);
  });

  it("no roxo a faixa máxima é a própria falta (não há nível acima)", () => {
    const sugestoes = montarSugestoesDeCompra(planoLocal("roxo"), "roxo", [], "2026-12-15");
    const cesta = sugestoes.find((s) => s.material === "CESTA_BASICA");
    expect(cesta).toMatchObject({
      quantidadeSugerida: 28589,
      faixaMinima: 8000,
      faixaMaxima: 28589,
    });
  });
});
