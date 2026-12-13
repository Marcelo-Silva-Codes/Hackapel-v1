// Cliente da API do S.U.P.R.I. chamado direto do navegador (o back-end roda na
// máquina do usuário). Quando a API não responde, cada operação cai num
// estoque local em memória para a tela continuar utilizável.
import {
  CATALOGO,
  aplicarCompra,
  aplicarEntradaNota,
  buscarNivel,
  comoNumero,
  ehRegistro,
  estoqueBaixo,
  interpretarPrevisao,
  montarPedidoPrevisao,
  normalizarNome,
  previsaoLocal,
  primeiroNumero,
  primeiroTexto,
  rotuloMaterial,
  saldoAposAjuste,
  saldoAposCompra,
  type ConsultaPrevisao,
  type ItemPrevisao,
  type Material,
} from "./dominio";
import { extrairItensLocais } from "./nota-local";

const API_PREVISAO = (
  (import.meta.env["VITE_API_URL"] as string | undefined) ?? "http://localhost:8080/api"
).replace(/\/$/, "");

const API_ESTOQUE = (
  (import.meta.env["VITE_ESTOQUE_URL"] as string | undefined) ?? "http://localhost:8081/api"
).replace(/\/$/, "");

/** Erro devolvido pela API, com mensagem pronta para mostrar ao usuário. */
export class ApiErro extends Error {}
class ApiIndisponivel extends Error {}

export function mensagemDeErro(e: unknown): string {
  return e instanceof ApiErro ? e.message : "Não foi possível concluir a operação. Tente novamente.";
}

// ---- chamada HTTP ------------------------------------------------------------------
async function chamar(caminho: string, init?: RequestInit, tempoMs = 8000): Promise<unknown> {
  const base = caminho.startsWith("/previsao/") ? API_PREVISAO : API_ESTOQUE;
  let resp: Response;
  try {
    resp = await fetch(`${base}${caminho}`, { ...init, signal: AbortSignal.timeout(tempoMs) });
  } catch {
    throw new ApiIndisponivel();
  }
  const ehJson = (resp.headers.get("content-type") ?? "").includes("json");
  if (!ehJson) {
    if (resp.ok && (await resp.text()).trim() === "") return null;
    if (resp.status === 400) throw new ApiErro("O servidor recusou os dados enviados. Revise e tente de novo.");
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

const json = (metodo: string, corpo: unknown): RequestInit => ({
  method: metodo,
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify(corpo),
});

async function comFallback<T>(remoto: () => Promise<T>, local: () => T): Promise<T> {
  try {
    return await remoto();
  } catch (e) {
    if (e instanceof ApiIndisponivel) return local();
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

export interface ResultadoPrevisao {
  itens: ItemPrevisao[];
  /** api: veio do servidor; local: API indisponível; formato: resposta não reconhecida. */
  origem: "api" | "local" | "formato";
  /** Explicação do cenário devolvida pelo servidor, quando houver. */
  explicacao: string | null;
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
const SALDOS_INICIAIS = [120, 300, 900, 1500, 2600, 3000, 5200, 6, 4, 150, 400, 500, 90, 60, 1800, 200, 40, 180];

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

function avisosLocais(): Aviso[] {
  return materiaisLocais
    .filter(estoqueBaixo)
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
    materiaisLocais = materiaisLocais.map((m) => (m.id === existente.id ? { ...m, ...novo, nome: chave } : m));
  } else {
    materiaisLocais = [...materiaisLocais, { ...novo, nome: chave, id: String(proximoId++) }];
  }
}

function movimentarLocal(id: string, delta: number): void {
  const alvo = materiaisLocais.find((m) => m.id === id);
  if (!alvo) throw new ApiErro("Material não encontrado.");
  const novo = saldoAposAjuste(alvo.quantidadeAtual, delta);
  materiaisLocais = materiaisLocais.map((m) => (m.id === id ? { ...m, quantidadeAtual: novo } : m));
}

function confirmarLocal(itens: readonly ItemNota[]): void {
  materiaisLocais = aplicarEntradaNota(materiaisLocais, itens, () => String(proximoId++));
}

// ---- operações ---------------------------------------------------------------------
async function materiaisRemotos(): Promise<Material[]> {
  return comoLista(await chamar("/materiais"), ["materiais", "content", "dados"])
    .map(paraMaterial)
    .filter((m): m is Material => m !== null);
}

export function listarMateriais(): Promise<Material[]> {
  return comFallback(materiaisRemotos, () => materiaisLocais);
}

export function listarAvisosAbertos(): Promise<Aviso[]> {
  return comFallback(
    async () =>
      comoLista(await chamar("/avisos?apenasAbertos=true"), ["avisos", "content", "dados"])
        .map(paraAviso)
        .filter((a): a is Aviso => a !== null),
    avisosLocais,
  );
}

const movimentarRemoto = (id: string, deltaQuantidade: number): Promise<unknown> =>
  chamar(`/materiais/${encodeURIComponent(id)}/movimentar`, json("PATCH", { deltaQuantidade }));

/**
 * Compra feita: resolve o aviso e dá entrada da quantidade sugerida no estoque.
 * Se o servidor já somou a compra ao resolver, a entrada não é enviada de novo.
 */
export function resolverAviso(aviso: Aviso): Promise<void> {
  const chave = normalizarNome(aviso.materialNome);
  const achar = (lista: readonly Material[]) => lista.find((m) => normalizarNome(m.nome) === chave);
  return comFallback(
    async () => {
      const antes = achar(await materiaisRemotos());
      await chamar(`/avisos/${encodeURIComponent(aviso.id)}/resolver`, { method: "PATCH" });
      if (!antes) return;
      const depois = achar(await materiaisRemotos());
      if (!depois || depois.quantidadeAtual > antes.quantidadeAtual) return;
      const delta = saldoAposCompra(depois, aviso.quantidadeSugerida) - depois.quantidadeAtual;
      if (delta > 0) await movimentarRemoto(depois.id, delta);
    },
    () => {
      materiaisLocais = aplicarCompra(materiaisLocais, aviso.materialNome, aviso.quantidadeSugerida);
    },
  );
}

export function movimentarMaterial(id: string, deltaQuantidade: number): Promise<void> {
  return comFallback(
    async () => {
      await movimentarRemoto(id, deltaQuantidade);
    },
    () => movimentarLocal(id, deltaQuantidade),
  );
}

/**
 * Define o saldo exato do material. A API só movimenta por diferença, então o
 * saldo atual é lido antes e a diferença até o valor pedido é enviada.
 */
export function definirSaldoMaterial(id: string, quantidade: number): Promise<void> {
  const saldo = Math.max(0, quantidade);
  return comFallback(
    async () => {
      const atual = (await materiaisRemotos()).find((m) => m.id === id);
      if (!atual) throw new ApiErro("Material não encontrado.");
      const delta = saldo - atual.quantidadeAtual;
      if (delta !== 0) await movimentarRemoto(id, delta);
    },
    () => {
      if (!materiaisLocais.some((m) => m.id === id)) throw new ApiErro("Material não encontrado.");
      materiaisLocais = materiaisLocais.map((m) => (m.id === id ? { ...m, quantidadeAtual: saldo } : m));
    },
  );
}

export function salvarMaterial(novo: NovoMaterial): Promise<void> {
  return comFallback(
    async () => {
      await chamar("/materiais", json("POST", novo));
    },
    () => salvarLocal(novo),
  );
}

export function preverAntecipada(consulta: ConsultaPrevisao): Promise<ResultadoPrevisao> {
  const local = () => previsaoLocal(buscarNivel(consulta.aviso));
  return comFallback<ResultadoPrevisao>(
    async () => {
      const corpo = await chamar("/previsao/antecipada", json("POST", montarPedidoPrevisao(consulta)));
      const itens = interpretarPrevisao(corpo);
      const explicacao = ehRegistro(corpo)
        ? primeiroTexto(corpo, ["explicacao", "justificativa", "cenario", "resumo", "mensagem"])
        : null;
      return itens ? { itens, origem: "api", explicacao } : { itens: local(), origem: "formato", explicacao };
    },
    () => ({ itens: local(), origem: "local", explicacao: null }),
  );
}

/**
 * Itens da nota: primeiro os que a API extrair; se ela estiver fora do ar, falhar
 * ou não devolver itens, o arquivo é lido aqui mesmo no navegador. Lista vazia
 * significa que nada pôde ser lido e o preenchimento é manual.
 */
export async function extrairNota(arquivo: File): Promise<ItemNota[]> {
  const remotos = await comFallback<ItemNota[]>(
    async () => {
      const form = new FormData();
      form.append("arquivo", arquivo);
      const corpo = await chamar("/notas-fiscais/extrair", { method: "POST", body: form }, 90000);
      return comoLista(corpo, ["itens", "itensExtraidos", "materiais"])
        .map(paraItemNota)
        .filter((i): i is ItemNota => i !== null && i.nome.trim() !== "");
    },
    () => [],
  ).catch((): ItemNota[] => []);
  if (remotos.length > 0) return remotos;
  const locais = await extrairItensLocais(arquivo).catch(() => []);
  return locais.map((i) => ({ ...i, bruto: {} }));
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
      await chamar("/notas-fiscais/confirmar", json("POST", { itensConfirmados }));
    },
    () => confirmarLocal(itens),
  );
}
