// Regras de domínio do S.U.P.R.I. (puras, sem rede): níveis de resposta, leitura do plano
// devolvido pelo back-end, plano local de demonstração e cruzamento previsão x estoque.

/**
 * Chave de comparação de materiais: sem acento, maiúscula, espaços e símbolos viram "_".
 * Assim "Cesta básica" (digitado no estoque), "CESTA BÁSICA" (salvo pelo back de estoque) e
 * "cesta_basica" (código da previsão) são o mesmo material no cruzamento.
 */
export const normalizarNome = (nome: string): string =>
  nome
    .normalize("NFD")
    .replace(/[̀-ͯ]/g, "")
    .trim()
    .toUpperCase()
    .replace(/[^A-Z0-9]+/g, "_")
    .replace(/^_+|_+$/g, "");

export type NivelId = "verde" | "amarelo" | "laranja" | "vermelho" | "roxo";

export interface NivelResposta {
  id: NivelId;
  rotulo: string;
  /** Situação que o nível representa, mostrada entre parênteses no seletor. */
  descricao: string;
  casas: number;
  pessoas: number;
}

// Casas de cada nível (mapa de cotas, Decreto 7.072/2025 × CNEFE/IBGE) e pessoas em abrigos
// (683 de 2024, proporcionais às casas). São os mesmos números do back-end.
export const NIVEIS: readonly NivelResposta[] = [
  { id: "verde", rotulo: "Verde", descricao: "Normalidade", casas: 0, pessoas: 0 },
  { id: "amarelo", rotulo: "Amarelo", descricao: "Moderado", casas: 2480, pessoas: 159 },
  { id: "laranja", rotulo: "Laranja", descricao: "Alto", casas: 5861, pessoas: 375 },
  { id: "vermelho", rotulo: "Vermelho", descricao: "Muito Alto", casas: 10680, pessoas: 683 },
  { id: "roxo", rotulo: "Roxo", descricao: "Extremo", casas: 38166, pessoas: 2441 },
];

export const NIVEL_PADRAO: NivelResposta = NIVEIS[1]!;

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

// ---- plano por nível ---------------------------------------------------------------

/** As duas listas que o back-end devolve em cada nível. */
export type ListaId = "abrigo" | "familias";

export interface ItemPrevisao {
  material: string;
  quantidade: number;
  /** Unidade informada pelo back-end (ex.: "L" para água, "PAC" para fralda). */
  unidade?: string;
}

export interface PlanoNivel {
  id: NivelId;
  casas: number;
  pessoasEmAbrigos: number;
  /** Descrição do cenário do mapa (null no verde). */
  cenario: string | null;
  /** Para montar os abrigos. */
  abrigo: ItemPrevisao[];
  /** Para entregar às famílias atingidas. */
  familias: ItemPrevisao[];
}

/** Resposta do back-end: os 5 níveis e o mais provável (o aviso, ou mais grave pela régua do São Gonçalo). */
/**
 * PREVISÃO PRINCIPAL do servidor: nível da água -> casas atingidas -> pessoas -> compras; a chuva define
 * os dias de atendimento. Muda a cada centímetro de água e a cada milímetro de chuva.
 */
export interface PrevisaoAgua {
  /** Régua usada: São Gonçalo, Lagoa, ou "aviso" (sem nível de água: casas do nível do aviso). */
  base: "sao_goncalo" | "lagoa" | "aviso";
  nivelAguaM: number | null;
  casas: number;
  casasMin: number;
  casasMax: number;
  pessoasAtingidas: number;
  pessoasEmAbrigos: number;
  familiasAtendidas: number;
  pessoasForaDeCasa: number;
  dias: number;
  /** Nível do mapa com número de casas mais próximo do previsto. */
  nivelEquivalente: NivelId;
  /** Casas DANIFICADAS previstas pelo modelo treinado (XGBoost), pela chuva. */
  danos: DanosModelo | null;
  abrigo: ItemPrevisao[];
  familias: ItemPrevisao[];
}

export interface EventoParecido {
  municipio: string;
  uf: string;
  data: string;
  casas: number;
  chuva3dMm: number;
}

/** Previsão do modelo treinado: casas danificadas (com faixa de 10–90%) e eventos passados parecidos. */
export interface DanosModelo {
  modelo: string;
  casas: number;
  casasMin: number;
  casasMax: number;
  pessoas: number;
  eventosParecidos: EventoParecido[];
}

/** Resposta do back-end: a previsão principal, o nível mais provável e os 5 níveis para comparar. */
export interface PlanoAntecipado {
  nivelMaisProvavel: NivelId;
  /** null quando a API não respondeu (o plano local não calcula a previsão pela água). */
  previsao: PrevisaoAgua | null;
  niveis: PlanoNivel[];
}

interface MaterialCatalogo {
  chave: string;
  rotulo: string;
  unidade: string;
  lista: ListaId;
  /** Quantidade em cada nível: amarelo, laranja, vermelho, roxo (verde é 0). */
  porNivel: readonly [number, number, number, number];
}

const m = (
  lista: ListaId,
  chave: string,
  rotulo: string,
  unidade: string,
  ...porNivel: [number, number, number, number]
): MaterialCatalogo => ({ chave, rotulo, unidade, lista, porNivel });

// Os 18 materiais, com as quantidades que o back-end devolve hoje (POST /previsao/antecipada).
// Usadas só quando a API não responde (modo de demonstração). Se as regras do back mudarem,
// atualizar aqui também.
export const CATALOGO: readonly MaterialCatalogo[] = [
  // Abrigo: compras de Pelotas em 2024 proporcionais às casas; colchão 1 por pessoa; lanche 2 por pessoa por dia × 15 dias.
  m("abrigo", "colchao", "Colchão", "UN", 159, 375, 683, 2441),
  m("abrigo", "lanche", "Lanche", "UN", 4770, 11250, 20490, 73230),
  m("abrigo", "sabao_em_po", "Sabão em pó", "UN", 233, 549, 1000, 3574),
  m("abrigo", "agua_sanitaria_2l", "Água sanitária 2 L", "GAL", 233, 549, 1000, 3574),
  m("abrigo", "detergente", "Detergente", "UN", 233, 549, 1000, 3574),
  m("abrigo", "pano_limpeza", "Pano de limpeza", "UN", 233, 549, 1000, 3574),
  m("abrigo", "esponja", "Esponja", "PAC", 465, 1098, 2000, 7148),
  m("abrigo", "gas_glp_13kg", "Gás GLP 13 kg", "UN", 24, 55, 100, 358),
  m("abrigo", "chuveiro", "Chuveiro", "UN", 24, 55, 100, 358),
  m("abrigo", "bota_borracha", "Bota de borracha", "PAR", 24, 55, 100, 358),
  // Famílias atingidas: Portaria SDS-PE 2976/2025, pessoas fora de casa e bebês de 0 a 2 anos.
  m("familias", "cesta_basica", "Cesta básica", "UN", 1858, 4391, 8000, 28589),
  m("familias", "agua_mineral", "Água mineral", "L", 37160, 87820, 160000, 571780),
  m("familias", "kit_higiene", "Kit de higiene", "UN", 1858, 4391, 8000, 28589),
  m("familias", "kit_limpeza", "Kit de limpeza", "UN", 1858, 4391, 8000, 28589),
  m("familias", "lencol", "Lençol", "UN", 930, 2196, 4000, 14296),
  m("familias", "cobertor", "Cobertor", "UN", 465, 1098, 2000, 7148),
  m("familias", "travesseiro", "Travesseiro", "UN", 465, 1098, 2000, 7148),
  m("familias", "fralda", "Fralda", "PAC", 423, 996, 1812, 6471),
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

/** Plano local (mesmos números do back-end), usado quando a API não responde. */
export function planoLocal(aviso: NivelId): PlanoAntecipado {
  const itens = (nivel: NivelId, lista: ListaId): ItemPrevisao[] => {
    const i = INDICE_NIVEL[nivel];
    if (i < 0) return []; // verde: nada a comprar
    return CATALOGO.filter((mat) => mat.lista === lista).map((mat) => ({
      material: mat.chave,
      quantidade: mat.porNivel[i] ?? 0,
      unidade: mat.unidade,
    }));
  };
  return {
    nivelMaisProvavel: aviso,
    previsao: null,
    niveis: NIVEIS.map((n) => ({
      id: n.id,
      casas: n.casas,
      pessoasEmAbrigos: n.pessoas,
      cenario: null,
      abrigo: itens(n.id, "abrigo"),
      familias: itens(n.id, "familias"),
    })),
  };
}

function lerItens(lista: unknown): ItemPrevisao[] {
  const materiais = ehRegistro(lista) ? lista["materiais"] : null;
  if (!Array.isArray(materiais)) return [];
  const itens: ItemPrevisao[] = [];
  for (const bruto of materiais) {
    if (!ehRegistro(bruto)) continue;
    const material = primeiroTexto(bruto, ["material"]);
    const quantidade = comoNumero(bruto["quantidade"]);
    if (material === null || quantidade === null) continue;
    const unidade = primeiroTexto(bruto, ["unidade"]);
    itens.push(unidade === null ? { material, quantidade } : { material, quantidade, unidade });
  }
  return itens;
}

/**
 * Lê a resposta do back-end (POST /previsao/antecipada):
 * { nivelMaisProvavel: 1..5, niveis: [{ cor, casas, pessoasEmAbrigos, cenario, abrigo: {materiais}, familiasAtingidas: {materiais} }] }.
 * Devolve null se o formato não for esse.
 */
export function interpretarPlano(json: unknown): PlanoAntecipado | null {
  if (!ehRegistro(json) || !Array.isArray(json["niveis"])) return null;
  const niveis: PlanoNivel[] = [];
  for (const bruto of json["niveis"]) {
    if (!ehRegistro(bruto)) continue;
    const nivel = NIVEIS.find((n) => n.id === primeiroTexto(bruto, ["cor"]));
    if (!nivel) continue;
    niveis.push({
      id: nivel.id,
      casas: comoNumero(bruto["casas"]) ?? nivel.casas,
      pessoasEmAbrigos: comoNumero(bruto["pessoasEmAbrigos"]) ?? nivel.pessoas,
      cenario: primeiroTexto(bruto, ["cenario"]),
      abrigo: lerItens(bruto["abrigo"]),
      familias: lerItens(bruto["familiasAtingidas"]),
    });
  }
  if (niveis.length === 0) return null;
  // nivelMaisProvavel vem como número (1 = verde ... 5 = roxo).
  const indice = comoNumero(json["nivelMaisProvavel"]);
  const maisProvavel = indice !== null ? NIVEIS[indice - 1] : undefined;
  return {
    nivelMaisProvavel: maisProvavel?.id ?? niveis[0]!.id,
    previsao: lerPrevisao(json["previsao"]),
    niveis,
  };
}

function lerPrevisao(bruto: unknown): PrevisaoAgua | null {
  if (!ehRegistro(bruto)) return null;
  const casas = comoNumero(bruto["casas"]);
  if (casas === null) return null;
  const num = (chave: string) => comoNumero(bruto[chave]) ?? 0;
  const base = primeiroTexto(bruto, ["base"]);
  const equivalente = NIVEIS[(comoNumero(bruto["nivelEquivalente"]) ?? 1) - 1] ?? NIVEIS[0]!;
  return {
    base: base === "sao_goncalo" || base === "lagoa" ? base : "aviso",
    nivelAguaM: comoNumero(bruto["nivelAguaM"]),
    casas,
    casasMin: comoNumero(bruto["casasMin"]) ?? casas,
    casasMax: comoNumero(bruto["casasMax"]) ?? casas,
    pessoasAtingidas: num("pessoasAtingidas"),
    pessoasEmAbrigos: num("pessoasEmAbrigos"),
    familiasAtendidas: num("familias"),
    pessoasForaDeCasa: num("pessoasForaDeCasa"),
    dias: num("diasAtendimento"),
    nivelEquivalente: equivalente.id,
    danos: lerDanos(bruto["danos"]),
    abrigo: lerItens(bruto["abrigo"]),
    familias: lerItens(bruto["familiasAtingidas"]),
  };
}

// ---- estoque -----------------------------------------------------------------------

export interface Material {
  id: string;
  nome: string;
  unidade: string;
  quantidadeAtual: number;
  estoqueMinimo: number;
}

export const estoqueBaixo = (m: Pick<Material, "quantidadeAtual" | "estoqueMinimo">): boolean =>
  m.quantidadeAtual <= m.estoqueMinimo;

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
      // Unidade: a da previsão (back-end) primeiro, para o "necessário" sair na unidade certa.
      unidade: item.unidade || estoque?.unidade || (CATALOGO_POR_NOME.get(chave)?.unidade ?? ""),
      necessario: item.quantidade,
      saldo,
      falta: Math.max(0, item.quantidade - saldo),
      cadastrado: estoque !== undefined,
    };
  });
}

// ---- avisos de compra a partir da previsão -----------------------------------------

/** Corpo de POST /avisos/ia-local no back de estoque. */
export interface SugestaoCompra {
  material: string;
  quantidadeSugerida: number;
  faixaMinima: number;
  faixaMaxima: number;
  mensagem: string;
}

/**
 * Para cada material com falta no nível escolhido, uma sugestão de compra:
 * quantidade = falta (necessário − saldo); faixa = falta no nível abaixo até a falta no nível
 * acima (o que comprar se o evento for um pouco menor ou maior que o previsto).
 */
export function montarSugestoesDeCompra(
  plano: PlanoAntecipado,
  nivelId: NivelId,
  materiais: readonly Material[],
  dataPrevista: string,
  /** Itens da previsão pela água; sem eles, usa os do nível. A faixa vem dos níveis vizinhos. */
  itensDaPrevisao?: ItemPrevisao[],
): SugestaoCompra[] {
  const i = NIVEIS.findIndex((n) => n.id === nivelId);
  const doNivel = (j: number) => {
    const id = NIVEIS[Math.min(Math.max(j, 0), NIVEIS.length - 1)]!.id;
    const x = plano.niveis.find((p) => p.id === id);
    return x ? [...x.abrigo, ...x.familias] : [];
  };
  const necessarioEm = (itens: ItemPrevisao[], chave: string) =>
    itens.find((it) => normalizarNome(it.material) === chave)?.quantidade ?? 0;
  const abaixo = doNivel(i - 1);
  const acima = doNivel(i + 1);
  const nivel = NIVEIS[i]!;
  const data = dataPrevista.replace(/^(\d{4})-(\d{2})-(\d{2})$/, "$3/$2/$1");

  return cruzarPrevisaoComEstoque(itensDaPrevisao ?? doNivel(i), materiais)
    .filter((l) => l.falta > 0)
    .map((l) => ({
      material: l.chave,
      quantidadeSugerida: l.falta,
      faixaMinima: Math.min(l.falta, Math.max(0, necessarioEm(abaixo, l.chave) - l.saldo)),
      faixaMaxima: Math.max(l.falta, necessarioEm(acima, l.chave) - l.saldo),
      mensagem:
        `Previsão de enchente para ${data}, ${itensDaPrevisao ? `pelo nível da água (equivalente ao ${nivel.rotulo})` : `nível ${nivel.rotulo}`}: necessário ${l.necessario} ${l.unidade}, ` +
        `saldo ${l.saldo}. Faixa: do nível abaixo ao nível acima.`,
    }));
}

// ---- leitura de JSON ---------------------------------------------------------------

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

function lerDanos(bruto: unknown): DanosModelo | null {
  if (!ehRegistro(bruto)) return null;
  const casas = comoNumero(bruto["casas"]);
  if (casas === null) return null;
  const lista = Array.isArray(bruto["eventosParecidos"]) ? bruto["eventosParecidos"] : [];
  return {
    modelo: primeiroTexto(bruto, ["modelo"]) ?? "Modelo treinado",
    casas,
    casasMin: comoNumero(bruto["casasMin"]) ?? casas,
    casasMax: comoNumero(bruto["casasMax"]) ?? casas,
    pessoas: comoNumero(bruto["pessoas"]) ?? 0,
    eventosParecidos: lista.filter(ehRegistro).map((e) => ({
      municipio: primeiroTexto(e, ["municipio"]) ?? "",
      uf: primeiroTexto(e, ["uf"]) ?? "",
      data: primeiroTexto(e, ["data"]) ?? "",
      casas: comoNumero(e["casas"]) ?? 0,
      chuva3dMm: comoNumero(e["chuva3dMm"]) ?? 0,
    })),
  };
}
