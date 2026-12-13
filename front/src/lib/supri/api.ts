// Cliente da API do S.U.P.R.I. chamado direto do navegador (os back-ends rodam na
// máquina do usuário). São dois servidores:
//   - previsão (VITE_API_URL, padrão localhost:8080): POST /previsao/antecipada;
//   - estoque  (VITE_ESTOQUE_URL, padrão localhost:8081): materiais, avisos e notas fiscais.
// Quando um servidor não responde, a operação cai num estoque local em memória para a tela
// continuar utilizável.
import {
  CATALOGO,
  comoNumero,
  ehRegistro,
  estoqueBaixo,
  interpretarPlano,
  montarPedidoPrevisao,
  normalizarNome,
  planoLocal,
  primeiroNumero,
  primeiroTexto,
  rotuloMaterial,
  type ConsultaPrevisao,
  type Material,
  type PlanoAntecipado,
  type SugestaoCompra,
} from "./dominio";

const API_BASE = (
  (import.meta.env["VITE_API_URL"] as string | undefined) ?? "http://localhost:8080/api"
).replace(/\/$/, "");
/** Back de estoque (pasta estoque-api/), separado do back de previsão. */
const ESTOQUE_BASE = (
  (import.meta.env["VITE_ESTOQUE_URL"] as string | undefined) ?? "http://localhost:8081/api"
).replace(/\/$/, "");

/** Erro devolvido pela API, com mensagem pronta para mostrar ao usuário. */
export class ApiErro extends Error {}
class ApiIndisponivel extends Error {}

export function mensagemDeErro(e: unknown): string {
  return e instanceof ApiErro
    ? e.message
    : "Não foi possível concluir a operação. Tente novamente.";
}

// ---- modo local (API indisponível) -------------------------------------------------
let modoLocal = false;
const ouvintes = new Set<() => void>();
function definirModo(valor: boolean) {
  if (valor === modoLocal) return;
  modoLocal = valor;
  ouvintes.forEach((f) => f());
}
export function assinarModoLocal(f: () => void): () => void {
  ouvintes.add(f);
  return () => {
    ouvintes.delete(f);
  };
}
export const lerModoLocal = (): boolean => modoLocal;

// ---- chamada HTTP ------------------------------------------------------------------
async function chamar(
  caminho: string,
  init?: RequestInit,
  tempoMs = 8000,
  base = API_BASE,
): Promise<unknown> {
  let resp: Response;
  try {
    resp = await fetch(`${base}${caminho}`, { ...init, signal: AbortSignal.timeout(tempoMs) });
  } catch {
    throw new ApiIndisponivel();
  }
  const ehJson = (resp.headers.get("content-type") ?? "").includes("json");
  if (!ehJson) {
    if (resp.ok && (await resp.text()).trim() === "") return null;
    if (resp.status === 400)
      throw new ApiErro("O servidor recusou os dados enviados. Revise e tente de novo.");
    // Qualquer outra resposta que não seja JSON não veio da API do S.U.P.R.I.
    throw new ApiIndisponivel();
  }
  const corpo: unknown = await resp.json().catch(() => null);
  if (!resp.ok) {
    const erro = ehRegistro(corpo) ? primeiroTexto(corpo, ["erro", "mensagem", "message"]) : null;
    throw new ApiErro(
      erro ??
        (resp.status === 400
          ? "O servidor recusou os dados enviados. Revise e tente de novo."
          : `O servidor respondeu com erro (${resp.status}). Tente novamente em instantes.`),
    );
  }
  return corpo;
}

/** Mesma chamada, no back de estoque. */
const chamarEstoque = (caminho: string, init?: RequestInit, tempoMs = 8000) =>
  chamar(caminho, init, tempoMs, ESTOQUE_BASE);

const json = (metodo: string, corpo: unknown): RequestInit => ({
  method: metodo,
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify(corpo),
});

async function comFallback<T>(remoto: () => Promise<T>, local: () => T): Promise<T> {
  try {
    const r = await remoto();
    definirModo(false);
    return r;
  } catch (e) {
    if (e instanceof ApiIndisponivel) {
      definirModo(true);
      return local();
    }
    throw e;
  }
}

function comoLista(v: unknown, chaves: readonly string[]): unknown[] {
  if (Array.isArray(v)) return v;
  if (ehRegistro(v)) {
    for (const c of chaves) {
      const interno = v[c];
      if (Array.isArray(interno)) return interno;
    }
  }
  return [];
}

// ---- tipos -------------------------------------------------------------------------
export interface Aviso {
  id: string;
  materialNome: string;
  quantidadeSugerida: number;
  faixaMinima: number;
  faixaMaxima: number;
  mensagem: string;
}

export interface NovoMaterial {
  nome: string;
  unidade: string;
  quantidadeAtual: number;
  estoqueMinimo: number;
}

export interface ItemNota {
  nome: string;
  quantidade: number;
  unidade: string;
  /** Campos originais devolvidos pela extração, reenviados na confirmação. */
  bruto: Record<string, unknown>;
}

export interface NotaExtraida {
  itens: ItemNota[];
  extraidoPorIa: boolean;
  /** Como foi lida e avisos de unidade, vindos do servidor. */
  observacao: string;
}

export interface ResultadoPrevisao {
  /** Os 5 níveis, cada um com as listas de abrigo e de famílias atingidas. */
  plano: PlanoAntecipado;
  /** api: veio do servidor; local: API indisponível; formato: resposta não reconhecida. */
  origem: "api" | "local" | "formato";
}

function paraMaterial(v: unknown): Material | null {
  if (!ehRegistro(v)) return null;
  const nome = primeiroTexto(v, ["nome", "materialNome"]);
  if (nome === null || v["id"] === undefined || v["id"] === null) return null;
  return {
    id: String(v["id"]),
    nome,
    unidade: primeiroTexto(v, ["unidade", "unidadeMedida"]) ?? "",
    quantidadeAtual: primeiroNumero(v, ["quantidadeAtual", "quantidade"]) ?? 0,
    estoqueMinimo: comoNumero(v["estoqueMinimo"]) ?? 0,
  };
}

function paraAviso(v: unknown): Aviso | null {
  if (!ehRegistro(v) || v["id"] === undefined || v["id"] === null) return null;
  return {
    id: String(v["id"]),
    materialNome: primeiroTexto(v, ["materialNome", "nome"]) ?? "Material",
    quantidadeSugerida: comoNumero(v["quantidadeSugerida"]) ?? 0,
    faixaMinima: comoNumero(v["faixaMinima"]) ?? 0,
    faixaMaxima: comoNumero(v["faixaMaxima"]) ?? 0,
    mensagem: primeiroTexto(v, ["mensagem"]) ?? "",
  };
}

function paraItemNota(v: unknown): ItemNota | null {
  if (!ehRegistro(v)) return null;
  return {
    nome: primeiroTexto(v, ["nome", "materialNome", "descricao"]) ?? "",
    quantidade: primeiroNumero(v, ["quantidade", "qtd"]) ?? 0,
    unidade: primeiroTexto(v, ["unidade", "unidadeMedida"]) ?? "un",
    bruto: v,
  };
}

// ---- estoque local (fallback) ------------------------------------------------------
const SALDOS_INICIAIS = [
  120, 300, 900, 1500, 2600, 3000, 5200, 6, 4, 150, 400, 500, 90, 60, 1800, 200, 40, 180,
];

let materiaisLocais: Material[] = CATALOGO.map((m, i) => {
  const saldo = SALDOS_INICIAIS[i] ?? 0;
  return {
    id: String(i + 1),
    nome: normalizarNome(m.chave),
    unidade: m.unidade,
    quantidadeAtual: saldo,
    // Alguns itens começam no mínimo ou abaixo dele para gerar avisos de compra.
    estoqueMinimo: i % 4 === 0 ? saldo + 40 : Math.round(saldo / 3),
  };
});
let proximoId = materiaisLocais.length + 1;
const avisosResolvidos = new Set<string>();
/** Avisos gerados pela previsão quando o back de estoque não responde. */
let avisosDaPrevisaoLocais: Aviso[] = [];

function avisosLocais(): Aviso[] {
  const daPrevisao = avisosDaPrevisaoLocais.filter((a) => !avisosResolvidos.has(a.id));
  return [...daPrevisao, ...avisosDeEstoqueBaixoLocais()];
}

function avisosDeEstoqueBaixoLocais(): Aviso[] {
  return materiaisLocais
    .filter((m) => estoqueBaixo(m) && !avisosResolvidos.has(m.id))
    .map((m) => {
      const sugerida = Math.max(1, m.estoqueMinimo * 2 - m.quantidadeAtual);
      return {
        id: m.id,
        materialNome: m.nome,
        quantidadeSugerida: sugerida,
        faixaMinima: Math.floor(sugerida * 0.8),
        faixaMaxima: Math.ceil(sugerida * 1.2),
        mensagem: `Saldo de ${rotuloMaterial(m.nome)} (${m.quantidadeAtual} ${m.unidade}) está no estoque mínimo (${m.estoqueMinimo}) ou abaixo dele.`,
      };
    });
}

function salvarLocal(novo: NovoMaterial): void {
  const chave = normalizarNome(novo.nome);
  const existente = materiaisLocais.find((m) => normalizarNome(m.nome) === chave);
  if (existente) {
    materiaisLocais = materiaisLocais.map((m) =>
      m.id === existente.id ? { ...m, ...novo, nome: chave } : m,
    );
    if (!estoqueBaixo(novo)) avisosResolvidos.delete(existente.id);
  } else {
    materiaisLocais = [...materiaisLocais, { ...novo, nome: chave, id: String(proximoId++) }];
  }
}

function movimentarLocal(id: string, delta: number): void {
  const alvo = materiaisLocais.find((m) => m.id === id);
  if (!alvo) throw new ApiErro("Material não encontrado.");
  const novo = alvo.quantidadeAtual + delta;
  if (novo < 0) throw new ApiErro("O estoque não pode ficar negativo.");
  materiaisLocais = materiaisLocais.map((m) => (m.id === id ? { ...m, quantidadeAtual: novo } : m));
  if (novo > alvo.estoqueMinimo) avisosResolvidos.delete(id);
}

function confirmarLocal(itens: readonly ItemNota[]): void {
  for (const item of itens) {
    const chave = normalizarNome(item.nome);
    const existente = materiaisLocais.find((m) => normalizarNome(m.nome) === chave);
    if (existente) movimentarLocal(existente.id, item.quantidade);
    else
      salvarLocal({
        nome: item.nome,
        unidade: item.unidade,
        quantidadeAtual: item.quantidade,
        estoqueMinimo: 0,
      });
  }
}

// ---- operações ---------------------------------------------------------------------
export function listarMateriais(): Promise<Material[]> {
  return comFallback(
    async () =>
      comoLista(await chamarEstoque("/materiais"), ["materiais", "content", "dados"])
        .map(paraMaterial)
        .filter((m): m is Material => m !== null),
    () => materiaisLocais,
  );
}

export function listarAvisosAbertos(): Promise<Aviso[]> {
  return comFallback(
    async () =>
      comoLista(await chamarEstoque("/avisos?apenasAbertos=true"), ["avisos", "content", "dados"])
        .map(paraAviso)
        .filter((a): a is Aviso => a !== null),
    avisosLocais,
  );
}

export function resolverAviso(id: string): Promise<void> {
  return comFallback(
    async () => {
      await chamarEstoque(`/avisos/${encodeURIComponent(id)}/resolver`, { method: "PATCH" });
    },
    () => {
      // "Compra feita" também soma a quantidade sugerida ao estoque (como o servidor faz).
      const aviso = avisosLocais().find((a) => a.id === id);
      if (aviso && !avisosResolvidos.has(id)) {
        avisosResolvidos.add(id);
        const chave = normalizarNome(aviso.materialNome);
        const existente = materiaisLocais.find((m) => normalizarNome(m.nome) === chave);
        if (existente) {
          materiaisLocais = materiaisLocais.map((m) =>
            m.id === existente.id
              ? { ...m, quantidadeAtual: m.quantidadeAtual + aviso.quantidadeSugerida }
              : m,
          );
        } else {
          materiaisLocais = [
            ...materiaisLocais,
            {
              id: String(proximoId++),
              nome: chave,
              unidade: "UN",
              quantidadeAtual: aviso.quantidadeSugerida,
              estoqueMinimo: 0,
            },
          ];
        }
      }
    },
  );
}

export function movimentarMaterial(id: string, deltaQuantidade: number): Promise<void> {
  return comFallback(
    async () => {
      await chamarEstoque(
        `/materiais/${encodeURIComponent(id)}/movimentar`,
        json("PATCH", { deltaQuantidade }),
      );
    },
    () => movimentarLocal(id, deltaQuantidade),
  );
}

export function salvarMaterial(novo: NovoMaterial): Promise<void> {
  return comFallback(
    async () => {
      await chamarEstoque("/materiais", json("POST", novo));
    },
    () => salvarLocal(novo),
  );
}

/**
 * Uma chamada devolve os 5 níveis: trocar de nível na tela não chama o servidor de novo.
 * Se a API não responder, usa o plano local (mesmos números do back-end).
 */
export function preverAntecipada(consulta: ConsultaPrevisao): Promise<ResultadoPrevisao> {
  const local = () => planoLocal(consulta.aviso);
  return comFallback<ResultadoPrevisao>(
    async () => {
      const corpo = await chamar(
        "/previsao/antecipada",
        json("POST", montarPedidoPrevisao(consulta)),
      );
      const plano = interpretarPlano(corpo);
      return plano ? { plano, origem: "api" } : { plano: local(), origem: "formato" };
    },
    () => ({ plano: local(), origem: "local" }),
  );
}

export function extrairNota(arquivo: File): Promise<NotaExtraida> {
  return comFallback<NotaExtraida>(
    async () => {
      const form = new FormData();
      form.append("arquivo", arquivo);
      const corpo = await chamarEstoque(
        "/notas-fiscais/extrair",
        { method: "POST", body: form },
        90000,
      );
      return {
        itens: comoLista(corpo, ["itens", "itensExtraidos", "materiais"])
          .map(paraItemNota)
          .filter((i): i is ItemNota => i !== null),
        extraidoPorIa: ehRegistro(corpo) && corpo["extraidoPorIa"] === true,
        observacao: (ehRegistro(corpo) && primeiroTexto(corpo, ["observacao"])) || "",
      };
    },
    () => ({ itens: [], extraidoPorIa: false, observacao: "" }),
  );
}

export function confirmarNota(itens: readonly ItemNota[]): Promise<void> {
  return comFallback(
    async () => {
      const itensConfirmados = itens.map((i) => ({
        ...i.bruto,
        nome: i.nome.trim(),
        quantidade: i.quantidade,
        unidade: i.unidade.trim(),
      }));
      await chamarEstoque("/notas-fiscais/confirmar", json("POST", { itensConfirmados }));
    },
    () => confirmarLocal(itens),
  );
}

/**
 * Manda as sugestões de compra da previsão para o back de estoque (POST /avisos/ia-local).
 * Elas aparecem na aba Estoque como avisos abertos, ao lado dos de estoque baixo.
 */
export function registrarSugestoesDeCompra(sugestoes: readonly SugestaoCompra[]): Promise<void> {
  return comFallback(
    async () => {
      for (const s of sugestoes) {
        await chamarEstoque("/avisos/ia-local", json("POST", s));
      }
    },
    () => {
      avisosDaPrevisaoLocais = [
        ...sugestoes.map((s, i) => ({
          id: `previsao-${Date.now()}-${i}`,
          materialNome: s.material,
          quantidadeSugerida: s.quantidadeSugerida,
          faixaMinima: s.faixaMinima,
          faixaMaxima: s.faixaMaxima,
          mensagem: s.mensagem,
        })),
        ...avisosDaPrevisaoLocais,
      ];
    },
  );
}
