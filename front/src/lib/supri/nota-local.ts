// Leitura local de notas fiscais (CSV, TXT, planilhas e XML), usada quando a API
// não devolve itens. As funções de texto, tabela e XML são puras e testáveis.
import { normalizarNome } from "./dominio";

export interface ItemLido {
  nome: string;
  quantidade: number;
  unidade: string;
}

const UNIDADES = new Set(
  "UN UND UNID UNIDADE GAL PAC PCT PAR KG G L LT ML CX FD DZ M M2 M3 SC TB RL FR PC PCS KIT".split(" "),
);

const semAcento = (t: string): string =>
  t
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .trim()
    .toLowerCase();

const texto = (v: unknown): string => (typeof v === "string" ? v.trim() : typeof v === "number" ? String(v) : "");

/** Lê números no formato brasileiro ("1.234,5") ou com ponto decimal ("1234.5"). */
export function lerNumero(v: unknown): number | null {
  if (typeof v === "number") return Number.isFinite(v) ? v : null;
  const t = texto(v).replace(/\s/g, "");
  if (!/^\d[\d.,]*$/.test(t)) return null;
  let limpo = t;
  if (t.includes(",")) {
    limpo =
      t.lastIndexOf(",") > t.lastIndexOf(".") ? t.replace(/\./g, "").replace(",", ".") : t.replace(/,/g, "");
  } else if (/^\d{1,3}(\.\d{3})+$/.test(t)) {
    limpo = t.replace(/\./g, "");
  }
  const n = Number(limpo);
  return Number.isFinite(n) ? n : null;
}

const ehUnidade = (t: string): boolean => UNIDADES.has(normalizarNome(t.split(/\s+/)[0] ?? "").replace(/\.$/, ""));

// Palavras de cabeçalho, da mais específica para a mais genérica.
const CAB_NOME = ["descricao", "xprod", "produto", "material", "mercadoria", "nome", "description", "name", "item"];
const CAB_QTD = ["quantidade", "quant", "qtde", "qtd", "qcom", "quantity", "qty"];
const CAB_UNIDADE = ["unidade", "unid", "ucom", "medida", "unit"];
const CAB_UNIDADE_EXATA = ["un", "und", "um"];

function acharColuna(cabecalho: readonly string[], palavras: readonly string[], exatas: readonly string[] = []): number {
  for (const p of palavras) {
    const i = cabecalho.findIndex((c) => c.includes(p));
    if (i >= 0) return i;
  }
  return cabecalho.findIndex((c) => exatas.includes(c));
}

function itemValido(nome: string, quantidade: number | null, unidade: string): ItemLido | null {
  if (!/[a-zA-ZÀ-ú]/.test(nome) || quantidade === null || quantidade <= 0) return null;
  return { nome: nome.trim(), quantidade, unidade: unidade.trim() || "UN" };
}

/** Linha sem cabeçalho: acha a unidade conhecida, a quantidade ao lado dela e o nome. */
function itemDaLinha(celulasBrutas: readonly unknown[]): ItemLido | null {
  const celulas: unknown[] = [];
  for (const c of celulasBrutas) {
    // "40 UN" numa célula só vira quantidade + unidade.
    const junto = typeof c === "string" ? /^(\d[\d.,]*)\s*([a-zA-Z].*)$/.exec(c.trim()) : null;
    if (junto && ehUnidade(junto[2] ?? "")) celulas.push(junto[1], junto[2]);
    else if (texto(c) !== "") celulas.push(c);
  }
  const numeros = celulas.map(lerNumero);
  const iUnidade = celulas.findIndex((c, i) => numeros[i] === null && ehUnidade(texto(c)));
  const iNome = celulas.findIndex((c, i) => numeros[i] === null && i !== iUnidade && /[a-zA-ZÀ-ú]/.test(texto(c)));
  if (iNome < 0) return null;
  const candidatos = iUnidade >= 0 ? [iUnidade - 1, iUnidade + 1] : [];
  const depoisDoNome = numeros.findIndex((n, i) => n !== null && i > iNome);
  candidatos.push(depoisDoNome, numeros.findIndex((n) => n !== null));
  const iQtd = candidatos.find((i) => i >= 0 && (numeros[i] ?? null) !== null) ?? -1;
  return itemValido(texto(celulas[iNome]), numeros[iQtd] ?? null, iUnidade >= 0 ? texto(celulas[iUnidade]) : "");
}

/** Extrai itens de linhas de tabela (planilha ou texto separado), com ou sem cabeçalho. */
export function itensDeTabela(linhas: readonly (readonly unknown[])[]): ItemLido[] {
  const cabecalhoEm = linhas.slice(0, 15).findIndex((linha) => {
    const cab = linha.map((c) => semAcento(texto(c)));
    const iQtd = acharColuna(cab, CAB_QTD);
    const iNome = acharColuna(cab, CAB_NOME);
    return linha.every((c) => lerNumero(c) === null) && iNome >= 0 && iQtd >= 0 && iNome !== iQtd;
  });
  if (cabecalhoEm < 0) return linhas.map(itemDaLinha).filter((i): i is ItemLido => i !== null);

  const cab = (linhas[cabecalhoEm] ?? []).map((c) => semAcento(texto(c)));
  const iNome = acharColuna(cab, CAB_NOME);
  const iQtd = acharColuna(cab, CAB_QTD);
  const iUnidade = acharColuna(cab, CAB_UNIDADE, CAB_UNIDADE_EXATA);
  return linhas
    .slice(cabecalhoEm + 1)
    .map((linha) => itemValido(texto(linha[iNome]), lerNumero(linha[iQtd]), iUnidade >= 0 ? texto(linha[iUnidade]) : ""))
    .filter((i): i is ItemLido => i !== null);
}

function dividir(linha: string, separador: string): string[] {
  const celulas: string[] = [];
  let atual = "";
  let entreAspas = false;
  for (const ch of linha) {
    if (ch === '"') entreAspas = !entreAspas;
    else if (ch === separador && !entreAspas) {
      celulas.push(atual.trim());
      atual = "";
    } else atual += ch;
  }
  celulas.push(atual.trim());
  return celulas;
}

/** Extrai itens de CSV/TXT: detecta ; tab | ou vírgula, ou colunas alinhadas por espaços. */
export function itensDeTexto(conteudo: string): ItemLido[] {
  const linhas = conteudo
    .replace(/^\uFEFF/, "")
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l !== "" && /^[\p{L}\p{N}"]/u.test(l));
  let separador: string | null = null;
  let maior = 0;
  for (const s of [";", "\t", "|", ","]) {
    const comSeparador = linhas.filter((l) => l.includes(s)).length;
    if (comSeparador > maior) {
      maior = comSeparador;
      separador = s;
    }
  }
  if (separador !== null && maior * 2 >= linhas.length) {
    const s = separador;
    return itensDeTabela(linhas.map((l) => dividir(l, s)));
  }
  // Sem separador: "nome   40 UN", com o nome antes do primeiro número isolado.
  return itensDeTabela(
    linhas.map((l) => {
      const partes = /^(.*?\D)\s+(\d[\d.,]*)\s*(.*)$/.exec(l);
      return partes ? [partes[1], partes[2], partes[3]] : [l];
    }),
  );
}

const XML_NOME = ["xprod", "descricao", "produto", "material", "mercadoria", "nome", "description", "name", "item"];
const XML_QTD = ["qcom", "quantidade", "quant", "qtde", "qtd", "quantity", "qty"];
const XML_UNIDADE = ["ucom", "unidade", "unid", "und", "un", "um", "unit", "medida"];

/** Extrai itens de XML (NF-e ou genérico): elementos com nome/descrição e quantidade. */
export function itensDeXml(conteudo: string): ItemLido[] {
  const doc = new DOMParser().parseFromString(conteudo, "application/xml");
  if (doc.getElementsByTagName("parsererror").length > 0) return [];
  const itens: ItemLido[] = [];
  for (const el of Array.from(doc.getElementsByTagName("*"))) {
    const campos = new Map<string, string>();
    for (const a of Array.from(el.attributes)) campos.set(semAcento(a.localName), a.value);
    for (const filho of Array.from(el.children)) {
      if (filho.children.length === 0) campos.set(semAcento(filho.localName), filho.textContent ?? "");
    }
    const achar = (chaves: readonly string[]) => chaves.map((c) => campos.get(c)).find((v) => v !== undefined && v.trim() !== "");
    const nome = achar(XML_NOME);
    const qtd = achar(XML_QTD);
    if (nome === undefined || qtd === undefined) continue;
    // XML usa ponto decimal ("10.000" são dez unidades).
    const numero = /^\d+(\.\d+)?$/.test(qtd.trim()) ? Number(qtd) : lerNumero(qtd);
    const item = itemValido(nome, numero, achar(XML_UNIDADE) ?? "");
    if (item) itens.push(item);
  }
  return itens;
}

/** Lê o arquivo no navegador conforme a extensão (ou o conteúdo, se a extensão não ajudar). */
export async function extrairItensLocais(arquivo: File): Promise<ItemLido[]> {
  const extensao = arquivo.name.toLowerCase().split(".").pop() ?? "";
  if (extensao === "xlsx" || extensao === "xls") {
    const XLSX = await import("xlsx");
    const pasta = XLSX.read(await arquivo.arrayBuffer());
    return pasta.SheetNames.flatMap((nome) => {
      const planilha = pasta.Sheets[nome];
      if (!planilha) return [];
      return itensDeTabela(XLSX.utils.sheet_to_json<unknown[]>(planilha, { header: 1, defval: "" }));
    });
  }
  if (!["csv", "txt", "xml", "tsv"].includes(extensao) && !arquivo.type.startsWith("text/")) return [];
  const conteudo = await arquivo.text();
  return extensao === "xml" || conteudo.trimStart().startsWith("<") ? itensDeXml(conteudo) : itensDeTexto(conteudo);
}
