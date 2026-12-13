// Regras de domínio do S.U.P.R.I. (puras, sem rede): níveis de resposta,
// estimativa local de materiais e cruzamento previsão x estoque.

export const normalizarNome = (nome: string): string => nome.trim().toUpperCase();

export type NivelId = "verde" | "amarelo" | "laranja" | "vermelho" | "roxo";

export interface NivelResposta {
  id: NivelId;
  rotulo: string;
  /** Situação que o nível representa, mostrada entre parênteses no seletor. */
  descricao: string;
  casas: number;
  pessoas: number;
}

export const NIVEIS: readonly NivelResposta[] = [
  { id: "verde", rotulo: "Verde", descricao: "Normalidade", casas: 0, pessoas: 0 },
  { id: "amarelo", rotulo: "Amarelo", descricao: "Moderado", casas: 2480, pessoas: 159 },
  { id: "laranja", rotulo: "Laranja", descricao: "Alto", casas: 5861, pessoas: 375 },
  { id: "vermelho", rotulo: "Vermelho", descricao: "Muito Alto", casas: 10680, pessoas: 683 },
  { id: "roxo", rotulo: "Roxo", descricao: "Extremo", casas: 38166, pessoas: 2441 },
];

export const NIVEL_PADRAO: NivelResposta = {
  id: "amarelo",
  rotulo: "Amarelo",
  descricao: "Moderado",
  casas: 2480,
  pessoas: 159,
};

export const rotuloCompleto = (nivel: NivelResposta): string =>
  `${nivel.rotulo} (${nivel.descricao})`;

/** O que o gestor informa no formulário antes de calcular a previsão. */
export interface ConsultaPrevisao {
  data: string;
  aviso: NivelId;
  nivelSaoGoncaloM: number;
  nivelLagoaM: number;
  chuvaPrevistaMm: number;
}

/** Corpo exato de POST /previsao/antecipada. */
export function montarPedidoPrevisao(consulta: ConsultaPrevisao) {
  return {
    tipo: "enchente",
    data: consulta.data,
    avisoInmet: consulta.aviso,
    nivelSaoGoncaloM: consulta.nivelSaoGoncaloM,
    nivelLagoaM: consulta.nivelLagoaM,
    chuvaPrevistaMm: consulta.chuvaPrevistaMm,
  };
}

export function buscarNivel(id: string | undefined): NivelResposta {
  return NIVEIS.find((n) => n.id === id) ?? NIVEL_PADRAO;
}

interface MaterialCatalogo {
  chave: string;
  rotulo: string;
  unidade: string;
  /** Quantidade prevista pelo modelo em cada nível: amarelo, laranja, vermelho, roxo (verde é 0). */
  porNivel: readonly [number, number, number, number];
}

const m = (
  chave: string,
  rotulo: string,
  unidade: string,
  ...porNivel: [number, number, number, number]
): MaterialCatalogo => ({ chave, rotulo, unidade, porNivel });

// Os 18 materiais da previsão, com as quantidades que o modelo treinado devolve
// por nível. Usadas somente quando a API não responde.
export const CATALOGO: readonly MaterialCatalogo[] = [
  m("colchao", "Colchão", "UN", 40, 94, 170, 608),
  m("lanche", "Lanche", "UN por dia", 326, 769, 1400, 5004),
  m("sabao_em_po", "Sabão em pó", "UN", 233, 549, 1000, 3574),
  m("agua_sanitaria_2l", "Água sanitária 2 L", "GAL", 233, 549, 1000, 3574),
  m("detergente", "Detergente", "UN", 233, 549, 1000, 3574),
  m("pano_limpeza", "Pano de limpeza", "UN", 233, 549, 1000, 3574),
  m("esponja", "Esponja", "PAC", 465, 1098, 2000, 7148),
  m("gas_glp_13kg", "Gás GLP 13 kg", "UN", 24, 55, 100, 358),
  m("chuveiro", "Chuveiro", "UN", 24, 55, 100, 358),
  m("bota_borracha", "Bota de borracha", "PAR", 24, 55, 100, 358),
  m("cesta_basica", "Cesta básica", "UN", 7697, 18190, 33145, 118445),
  m("agua_mineral", "Água mineral", "UN", 1439, 3400, 6195, 22137),
  m("kit_higiene", "Kit de higiene", "UN", 4960, 11722, 21360, 76332),
  m("fralda", "Fralda", "PAC", 1251, 2956, 5385, 19244),
  m("kit_limpeza", "Kit de limpeza", "UN", 2463, 5820, 10605, 37896),
  m("cobertor", "Cobertor", "UN", 1924, 4546, 8283, 29598),
  m("travesseiro", "Travesseiro", "UN", 3004, 7099, 12936, 46227),
  m("lencol", "Lençol", "UN", 1394, 3293, 6001, 21442),
];

const INDICE_NIVEL: Record<NivelId, number> = {
  verde: -1,
  amarelo: 0,
  laranja: 1,
  vermelho: 2,
  roxo: 3,
};

const CATALOGO_POR_NOME = new Map(CATALOGO.map((mat) => [normalizarNome(mat.chave), mat]));

export function rotuloMaterial(nome: string): string {
  return CATALOGO_POR_NOME.get(normalizarNome(nome))?.rotulo ?? nome.trim();
}

export interface ItemPrevisao {
  material: string;
  quantidade: number;
}

/** Previsão local (valores do modelo por nível), usada quando a API não responde. */
export function previsaoLocal(nivel: NivelResposta): ItemPrevisao[] {
  const i = INDICE_NIVEL[nivel.id];
  return CATALOGO.map((mat) => ({ material: mat.chave, quantidade: mat.porNivel[i] ?? 0 }));
}

export interface Material {
  id: string;
  nome: string;
  unidade: string;
  quantidadeAtual: number;
  estoqueMinimo: number;
}

export const estoqueBaixo = (m: Pick<Material, "quantidadeAtual" | "estoqueMinimo">): boolean =>
  m.quantidadeAtual <= m.estoqueMinimo;

/** Ajuste rápido de estoque: o saldo nunca fica negativo. */
export const saldoAposAjuste = (quantidadeAtual: number, delta: number): number =>
  Math.max(0, quantidadeAtual + delta);

/**
 * Saldo digitado no ajuste rápido: passa a ser o saldo exato do material
 * (substitui, não soma). Só vale um número inteiro a partir de 0.
 */
export function quantidadeDigitada(texto: string): number | null {
  const limpo = texto.trim();
  if (!/^\d+$/.test(limpo)) return null;
  const valor = Number(limpo);
  return Number.isSafeInteger(valor) ? valor : null;
}

/** Texto para busca: sem acentos, sem diferença de maiúsculas e sem espaços nas pontas. */
export const textoDeBusca = (texto: string): string =>
  texto
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .trim();

export const ORDENS_ESTOQUE = [
  { id: "az", rotulo: "A - Z" },
  { id: "za", rotulo: "Z - A" },
  { id: "maior", rotulo: "Maior quantidade" },
  { id: "menor", rotulo: "Menor quantidade" },
] as const;

export type OrdemEstoque = (typeof ORDENS_ESTOQUE)[number]["id"];

export const ehOrdemEstoque = (v: unknown): v is OrdemEstoque =>
  ORDENS_ESTOQUE.some((o) => o.id === v);

/**
 * Linhas da tabela de estoque: filtra pelo nome do material (como aparece na
 * tela) e ordena. Sem ordem escolhida, mantém a ordem do cadastro.
 */
export function filtrarEOrdenarEstoque<T extends Material>(
  materiais: readonly T[],
  busca: string,
  ordem?: OrdemEstoque,
): T[] {
  const termo = textoDeBusca(busca);
  const nome = (m: T) => rotuloMaterial(m.nome);
  const lista = materiais.filter(
    (m) =>
      termo === "" || textoDeBusca(nome(m)).includes(termo) || textoDeBusca(m.nome).includes(termo),
  );
  if (!ordem) return lista;
  const porNome = (a: T, b: T) => nome(a).localeCompare(nome(b), "pt-BR", { sensitivity: "base" });
  return lista.sort((a, b) => {
    if (ordem === "az") return porNome(a, b);
    if (ordem === "za") return porNome(b, a);
    const diferenca =
      ordem === "maior"
        ? b.quantidadeAtual - a.quantidadeAtual
        : a.quantidadeAtual - b.quantidadeAtual;
    return diferenca || porNome(a, b);
  });
}

/**
 * Saldo depois de uma compra feita: soma a quantidade sugerida no aviso e, se o
 * material estava no mínimo ou abaixo, garante que termine acima do mínimo.
 */
export function saldoAposCompra(
  m: Pick<Material, "quantidadeAtual" | "estoqueMinimo">,
  quantidadeSugerida: number,
): number {
  const novo = m.quantidadeAtual + Math.max(0, quantidadeSugerida);
  return estoqueBaixo(m) ? Math.max(novo, m.estoqueMinimo + 1) : novo;
}

/** Dá entrada da compra no material do aviso (nomes comparados já normalizados). */
export function aplicarCompra<T extends Material>(
  materiais: readonly T[],
  materialNome: string,
  quantidadeSugerida: number,
): T[] {
  const chave = normalizarNome(materialNome);
  return materiais.map((m) =>
    normalizarNome(m.nome) === chave
      ? { ...m, quantidadeAtual: saldoAposCompra(m, quantidadeSugerida) }
      : m,
  );
}

/**
 * Entrada de nota fiscal: soma cada item ao material de mesmo nome (normalizado)
 * ou cadastra um material novo, sem estoque mínimo, quando ele ainda não existe.
 */
export function aplicarEntradaNota(
  materiais: readonly Material[],
  itens: readonly { nome: string; quantidade: number; unidade: string }[],
  novoId: (chave: string) => string,
): Material[] {
  let lista = [...materiais];
  for (const item of itens) {
    const chave = normalizarNome(item.nome);
    const entrada = Math.max(0, item.quantidade);
    if (lista.some((m) => normalizarNome(m.nome) === chave)) {
      lista = lista.map((m) =>
        normalizarNome(m.nome) === chave
          ? { ...m, quantidadeAtual: m.quantidadeAtual + entrada }
          : m,
      );
    } else {
      lista.push({
        id: novoId(chave),
        nome: chave,
        unidade: item.unidade.trim(),
        quantidadeAtual: entrada,
        estoqueMinimo: 0,
      });
    }
  }
  return lista;
}

export interface LinhaPlano {
  chave: string;
  rotulo: string;
  unidade: string;
  necessario: number;
  saldo: number;
  falta: number;
  cadastrado: boolean;
}

/** Cruza cada material previsto com o saldo em estoque (nomes normalizados). */
export function cruzarPrevisaoComEstoque(
  previsao: readonly ItemPrevisao[],
  materiais: readonly Material[],
): LinhaPlano[] {
  const saldos = new Map<string, { saldo: number; unidade: string }>();
  for (const m of materiais) {
    const chave = normalizarNome(m.nome);
    const anterior = saldos.get(chave);
    saldos.set(chave, {
      saldo: (anterior?.saldo ?? 0) + m.quantidadeAtual,
      unidade: anterior?.unidade ?? m.unidade,
    });
  }
  return previsao.map((item) => {
    const chave = normalizarNome(item.material);
    const estoque = saldos.get(chave);
    const saldo = estoque?.saldo ?? 0;
    return {
      chave,
      rotulo: rotuloMaterial(item.material),
      unidade: estoque?.unidade || (CATALOGO_POR_NOME.get(chave)?.unidade ?? ""),
      necessario: item.quantidade,
      saldo,
      falta: Math.max(0, item.quantidade - saldo),
      cadastrado: estoque !== undefined,
    };
  });
}

export const ehRegistro = (v: unknown): v is Record<string, unknown> =>
  typeof v === "object" && v !== null && !Array.isArray(v);

export function comoNumero(v: unknown): number | null {
  const n =
    typeof v === "number"
      ? v
      : typeof v === "string" && v.trim() !== ""
        ? Number(v.replace(",", "."))
        : NaN;
  return Number.isFinite(n) ? n : null;
}

export function primeiroTexto(
  r: Record<string, unknown>,
  chaves: readonly string[],
): string | null {
  for (const c of chaves) {
    const v = r[c];
    if (typeof v === "string" && v.trim() !== "") return v;
  }
  return null;
}

export function primeiroNumero(
  r: Record<string, unknown>,
  chaves: readonly string[],
): number | null {
  for (const c of chaves) {
    const n = comoNumero(r[c]);
    if (n !== null) return n;
  }
  return null;
}

const CHAVES_NOME = ["material", "materialNome", "nome", "item"] as const;
const CHAVES_QTD = [
  "quantidade",
  "quantidadePrevista",
  "quantidadeNecessaria",
  "quantidadeSugerida",
  "previsao",
  "valor",
] as const;
const CHAVES_LISTA = ["materiais", "itens", "previsao", "previsoes", "resultado", "dados"] as const;

/** Lê a resposta da previsão em formatos comuns (lista de itens ou mapa material -> quantidade). */
export function interpretarPrevisao(json: unknown): ItemPrevisao[] | null {
  if (Array.isArray(json)) {
    const itens: ItemPrevisao[] = [];
    for (const bruto of json) {
      if (!ehRegistro(bruto)) continue;
      const material = primeiroTexto(bruto, CHAVES_NOME);
      const quantidade = primeiroNumero(bruto, CHAVES_QTD);
      if (material !== null && quantidade !== null) itens.push({ material, quantidade });
    }
    return itens.length > 0 ? itens : null;
  }
  if (ehRegistro(json)) {
    for (const c of CHAVES_LISTA) {
      if (c in json) {
        const interno = interpretarPrevisao(json[c]);
        if (interno) return interno;
      }
    }
    const entradas = Object.entries(json);
    if (entradas.length > 0 && entradas.every(([, v]) => comoNumero(v) !== null)) {
      return entradas.map(([material, v]) => ({ material, quantidade: comoNumero(v) ?? 0 }));
    }
  }
  return null;
}
