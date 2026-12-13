import { describe, expect, it } from "vitest";

import {
  CATALOGO,
  aplicarCompra,
  aplicarEntradaNota,
  NIVEIS,
  cruzarPrevisaoComEstoque,
  estoqueBaixo,
  filtrarEOrdenarEstoque,
  interpretarPrevisao,
  montarPedidoPrevisao,
  normalizarNome,
  previsaoLocal,
  quantidadeDigitada,
  saldoAposAjuste,
} from "@/lib/supri/dominio";
import { itensDeTabela, itensDeTexto, itensDeXml } from "@/lib/supri/nota-local";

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

  it("geram previsão local para os 18 materiais", () => {
    for (const nivel of NIVEIS) {
      expect(previsaoLocal(nivel).map((i) => i.material)).toEqual(CATALOGO.map((m) => m.chave));
    }
    expect(previsaoLocal(NIVEIS[0]!).every((i) => i.quantidade === 0)).toBe(true);
  });

  it("usam as quantidades do modelo por nível quando a API não responde", () => {
    const qtd = (nivel: number, material: string) =>
      previsaoLocal(NIVEIS[nivel]!).find((i) => i.material === material)?.quantidade;
    expect(qtd(1, "colchao")).toBe(40);
    expect(qtd(1, "lencol")).toBe(1394);
    expect(qtd(2, "cesta_basica")).toBe(18190);
    expect(qtd(3, "esponja")).toBe(2000);
    expect(qtd(4, "travesseiro")).toBe(46227);
  });
});

describe("cruzamento previsão x estoque", () => {
  it("normaliza nomes com trim e maiúsculas", () => {
    expect(normalizarNome("  colchao ")).toBe("COLCHAO");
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

describe("ajuste rápido de estoque", () => {
  it("soma ou retira 1 e nunca deixa o saldo negativo", () => {
    expect(saldoAposAjuste(5, 1)).toBe(6);
    expect(saldoAposAjuste(5, -1)).toBe(4);
    expect(saldoAposAjuste(0, -1)).toBe(0);
  });

  it("o número digitado vira o saldo exato (substitui, não soma) e reavalia o mínimo", () => {
    const m = { quantidadeAtual: 120, estoqueMinimo: 50 };
    expect(estoqueBaixo(m)).toBe(false);
    const saldo = quantidadeDigitada("20");
    expect(saldo).toBe(20);
    expect(estoqueBaixo({ ...m, quantidadeAtual: saldo ?? -1 })).toBe(true);
    expect(quantidadeDigitada("1000")).toBe(1000);
    expect(quantidadeDigitada("0")).toBe(0);
  });

  it("bloqueia saldo digitado negativo, quebrado ou que não é número", () => {
    for (const texto of ["", "-5", "2,5", "1.5", "abc"])
      expect(quantidadeDigitada(texto)).toBeNull();
  });
});

describe("busca e ordenação do estoque", () => {
  const mat = (id: string, nome: string, quantidadeAtual: number) => ({
    id,
    nome,
    unidade: "UN",
    quantidadeAtual,
    estoqueMinimo: 0,
  });
  const estoque = [
    mat("1", "COLCHAO", 120),
    mat("2", "AGUA_MINERAL", 500),
    mat("3", "LENCOL", 40),
    mat("4", "Lanterna", 500),
  ];
  const ids = (lista: { id: string }[]) => lista.map((m) => m.id);

  it("filtra pelo nome ignorando maiúsculas e acentos", () => {
    expect(ids(filtrarEOrdenarEstoque(estoque, "colchao"))).toEqual(["1"]);
    expect(ids(filtrarEOrdenarEstoque(estoque, "  COLCHÃO "))).toEqual(["1"]);
    expect(ids(filtrarEOrdenarEstoque(estoque, "agua"))).toEqual(["2"]);
    expect(ids(filtrarEOrdenarEstoque(estoque, "l"))).toEqual(["1", "2", "3", "4"]);
    expect(ids(filtrarEOrdenarEstoque(estoque, "xyz"))).toEqual([]);
  });

  it("sem ordem escolhida mantém a ordem do cadastro", () => {
    expect(ids(filtrarEOrdenarEstoque(estoque, ""))).toEqual(["1", "2", "3", "4"]);
  });

  it("ordena de A a Z e de Z a A pelo nome", () => {
    expect(ids(filtrarEOrdenarEstoque(estoque, "", "az"))).toEqual(["2", "1", "4", "3"]);
    expect(ids(filtrarEOrdenarEstoque(estoque, "", "za"))).toEqual(["3", "4", "1", "2"]);
  });

  it("ordena pela quantidade atual, da maior para a menor e da menor para a maior", () => {
    expect(ids(filtrarEOrdenarEstoque(estoque, "", "maior"))).toEqual(["2", "4", "1", "3"]);
    expect(ids(filtrarEOrdenarEstoque(estoque, "", "menor"))).toEqual(["3", "1", "2", "4"]);
  });

  it("ordena junto com a busca", () => {
    expect(ids(filtrarEOrdenarEstoque(estoque, "l", "menor").slice(0, 2))).toEqual(["3", "1"]);
    expect(ids(filtrarEOrdenarEstoque(estoque, "lan", "maior"))).toEqual(["4"]);
  });
});

describe("compra feita em um aviso", () => {
  const estoque = [
    { id: "1", nome: "COLCHAO", unidade: "UN", quantidadeAtual: 120, estoqueMinimo: 160 },
    { id: "2", nome: "Detergente", unidade: "UN", quantidadeAtual: 10, estoqueMinimo: 50 },
  ];

  it("soma a quantidade sugerida ao material do aviso, comparando nomes normalizados", () => {
    const depois = aplicarCompra(estoque, "  colchao ", 200);
    expect(depois.map((m) => m.quantidadeAtual)).toEqual([320, 10]);
    expect(estoqueBaixo(depois[0]!)).toBe(false);
  });

  it("deixa o material acima do estoque mínimo mesmo com sugestão pequena", () => {
    const depois = aplicarCompra(estoque, "DETERGENTE", 5);
    expect(depois[1]!.quantidadeAtual).toBe(51);
    expect(estoqueBaixo(depois[1]!)).toBe(false);
  });
});

describe("leitura da previsão do servidor", () => {
  it("aceita lista de itens e mapa material -> quantidade", () => {
    expect(interpretarPrevisao([{ material: "colchao", quantidade: 5 }])).toEqual([
      { material: "colchao", quantidade: 5 },
    ]);
    expect(interpretarPrevisao({ materiais: { colchao: 5, lanche: 9 } })).toEqual([
      { material: "colchao", quantidade: 5 },
      { material: "lanche", quantidade: 9 },
    ]);
    expect(interpretarPrevisao({ nada: "aqui" })).toBeNull();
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

describe("leitura local da nota fiscal", () => {
  it("lê CSV com ponto e vírgula, ignorando cabeçalho e linhas vazias", () => {
    expect(
      itensDeTexto(
        "Descrição;Quantidade;Unidade\n\ncolchao;40;UN\nagua_sanitaria_2l;1.233,5;GAL\n",
      ),
    ).toEqual([
      { nome: "colchao", quantidade: 40, unidade: "UN" },
      { nome: "agua_sanitaria_2l", quantidade: 1233.5, unidade: "GAL" },
    ]);
  });

  it("lê vírgula, tab e pipe sem cabeçalho", () => {
    expect(itensDeTexto("esponja,465,PAC\nbota_borracha,24,PAR")).toEqual([
      { nome: "esponja", quantidade: 465, unidade: "PAC" },
      { nome: "bota_borracha", quantidade: 24, unidade: "PAR" },
    ]);
    expect(itensDeTexto("cobertor\t12\tUN")).toEqual([
      { nome: "cobertor", quantidade: 12, unidade: "UN" },
    ]);
    expect(itensDeTexto("001|Arroz 5kg|KG|30|12,50")).toEqual([
      { nome: "Arroz 5kg", quantidade: 30, unidade: "KG" },
    ]);
  });

  it("lê TXT com colunas alinhadas por espaços", () => {
    const txt =
      "== amarelo: 2480 casas\nmaterial          quantidade unidade\n--------          ---------- -------\ncolchao                   40 UN\nlanche                   326 UN por dia\ngas_glp_13kg              24 UN";
    expect(itensDeTexto(txt)).toEqual([
      { nome: "colchao", quantidade: 40, unidade: "UN" },
      { nome: "lanche", quantidade: 326, unidade: "UN por dia" },
      { nome: "gas_glp_13kg", quantidade: 24, unidade: "UN" },
    ]);
  });

  it("lê linhas de planilha pelo cabeçalho, com números já numéricos", () => {
    expect(
      itensDeTabela([
        ["Nota 123", "", "", ""],
        ["Cód.", "Produto", "Qtd", "UN"],
        [10, "Detergente", 233, "UN"],
        [11, "", 5, "UN"],
        ["Total", "", "", ""],
      ]),
    ).toEqual([{ nome: "Detergente", quantidade: 233, unidade: "UN" }]);
  });

  it("lê XML de NF-e e XML genérico com atributos", () => {
    const nfe = `<nfeProc xmlns="http://www.portalfiscal.inf.br/nfe"><NFe><infNFe><emit><xNome>Loja</xNome></emit>
      <det nItem="1"><prod><cProd>1</cProd><xProd>COBERTOR</xProd><uCom>UN</uCom><qCom>10.0000</qCom></prod></det>
      <det nItem="2"><prod><xProd>FRALDA</xProd><uCom>PAC</uCom><qCom>3</qCom></prod></det></infNFe></NFe></nfeProc>`;
    expect(itensDeXml(nfe)).toEqual([
      { nome: "COBERTOR", quantidade: 10, unidade: "UN" },
      { nome: "FRALDA", quantidade: 3, unidade: "PAC" },
    ]);
    expect(
      itensDeXml('<nota><item descricao="Lençol" quantidade="7" unidade="UN"/></nota>'),
    ).toEqual([{ nome: "Lençol", quantidade: 7, unidade: "UN" }]);
  });

  it("não devolve nada quando o arquivo não tem itens", () => {
    expect(itensDeTexto("apenas um texto qualquer")).toEqual([]);
    expect(itensDeXml("<nota><emitente><nome>Loja</nome></emitente></nota>")).toEqual([]);
  });
});

describe("entrada de nota fiscal no estoque", () => {
  it("soma ao material existente (nome normalizado) e cadastra o que não existe", () => {
    const depois = aplicarEntradaNota(
      [{ id: "1", nome: "COLCHAO", unidade: "UN", quantidadeAtual: 120, estoqueMinimo: 160 }],
      [
        { nome: " colchao ", quantidade: 50, unidade: "UN" },
        { nome: "Lanterna", quantidade: 8, unidade: "UN" },
        { nome: "lanterna", quantidade: 2, unidade: "UN" },
      ],
      () => "novo",
    );
    expect(depois).toEqual([
      { id: "1", nome: "COLCHAO", unidade: "UN", quantidadeAtual: 170, estoqueMinimo: 160 },
      { id: "novo", nome: "LANTERNA", unidade: "UN", quantidadeAtual: 10, estoqueMinimo: 0 },
    ]);
    expect(estoqueBaixo(depois[0]!)).toBe(false);
  });
});
