import { useQuery, useQueryClient } from "@tanstack/react-query";
import { createFileRoute } from "@tanstack/react-router";
import { useEffect, useMemo, useState, type FormEvent } from "react";

import { AvisoGestor } from "@/components/supri/cabecalho";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { materiaisQuery, previsaoQuery, useGerarAvisos } from "@/hooks/use-supri";
import {
  NIVEIS,
  NIVEL_PADRAO,
  comoNumero,
  cruzarPrevisaoComEstoque,
  montarSugestoesDeCompra,
  rotuloCompleto,
  type ConsultaPrevisao,
  type LinhaPlano,
  type NivelId,
} from "@/lib/supri/dominio";

const titulo = "Plano de Enchente e Compras · S.U.P.R.I.";
const descricao =
  "Estimativa de materiais por nível de resposta a enchentes em Pelotas, cruzada com o estoque da Defesa Civil.";

/** Consulta calculada (fica no endereço da página) e nível em comparação. */
interface Busca {
  data?: string;
  aviso?: string;
  saoGoncalo?: number;
  lagoa?: number;
  chuva?: number;
  nivel?: string;
}

function validarBusca(s: Record<string, unknown>): Busca {
  const busca: Busca = {};
  const texto = (v: unknown) => (typeof v === "string" && v !== "" ? v : undefined);
  const medida = (v: unknown) =>
    typeof v === "number" && Number.isFinite(v) && v >= 0 ? v : undefined;
  const data = texto(s["data"]);
  const aviso = texto(s["aviso"]);
  const nivel = texto(s["nivel"]);
  const saoGoncalo = medida(s["saoGoncalo"]);
  const lagoa = medida(s["lagoa"]);
  const chuva = medida(s["chuva"]);
  if (data !== undefined) busca.data = data;
  if (aviso !== undefined) busca.aviso = aviso;
  if (nivel !== undefined) busca.nivel = nivel;
  if (saoGoncalo !== undefined) busca.saoGoncalo = saoGoncalo;
  if (lagoa !== undefined) busca.lagoa = lagoa;
  if (chuva !== undefined) busca.chuva = chuva;
  return busca;
}

const FORMATO_DATA = /^(\d{4})-(\d{2})-(\d{2})$/;
const nivelDe = (id: string | undefined) => NIVEIS.find((x) => x.id === id);

function consultaDaBusca(b: Busca): ConsultaPrevisao | null {
  const aviso = nivelDe(b.aviso);
  if (!aviso || b.data === undefined || !FORMATO_DATA.test(b.data)) return null;
  if (b.saoGoncalo === undefined || b.lagoa === undefined || b.chuva === undefined) return null;
  return {
    data: b.data,
    aviso: aviso.id,
    nivelSaoGoncaloM: b.saoGoncalo,
    nivelLagoaM: b.lagoa,
    chuvaPrevistaMm: b.chuva,
  };
}

// The home route ships no og:image, so serve-time hosting can inject the
// project's social preview (explicit og:image or latest screenshot).
export const Route = createFileRoute("/")({
  validateSearch: validarBusca,
  head: () => ({
    meta: [
      { title: titulo },
      { name: "description", content: descricao },
      { property: "og:title", content: titulo },
      { property: "og:description", content: descricao },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary" },
    ],
  }),
  component: PlanoPage,
});

const n = new Intl.NumberFormat("pt-BR");
const DATA_PADRAO = "2026-12-15";
const dataPorExtenso = (data: string) => data.replace(FORMATO_DATA, "$3/$2/$1");

const COR_NIVEL: Record<NivelId, string> = {
  verde: "bg-level-verde",
  amarelo: "bg-level-amarelo",
  laranja: "bg-level-laranja",
  vermelho: "bg-level-vermelho",
  roxo: "bg-level-roxo",
};

const ORIGEM = {
  api: "Previsão calculada pelo servidor.",
  local: "Servidor indisponível: previsão local de demonstração (mesmas regras do servidor).",
  formato: "Resposta do servidor não reconhecida: previsão local de demonstração.",
} as const;

const cartao = "rounded-lg border border-border bg-card p-4 shadow-card sm:p-6";

// ---- última consulta no localStorage -------------------------------------------------
// A consulta calculada fica no endereço da página (?data=...&aviso=...). Ao trocar de aba e voltar
// pelo menu, o endereço volta sem esses parâmetros e a consulta sumia. Por isso a última consulta
// também fica salva no navegador e é restaurada quando a página abre sem consulta.
const CHAVE_CONSULTA = "supri:ultima-consulta";

function salvarConsulta(busca: Busca): void {
  try {
    localStorage.setItem(CHAVE_CONSULTA, JSON.stringify(busca));
  } catch {
    // Navegador sem localStorage (modo privado, bloqueado): só não lembra a consulta.
  }
}

function lerConsultaSalva(): Busca | null {
  try {
    const bruto = localStorage.getItem(CHAVE_CONSULTA);
    if (!bruto) return null;
    const busca = validarBusca(JSON.parse(bruto) as Record<string, unknown>);
    return consultaDaBusca(busca) ? busca : null;
  } catch {
    return null;
  }
}

const formDaConsulta = (c: ConsultaPrevisao) => ({
  data: c.data,
  aviso: c.aviso,
  saoGoncalo: String(c.nivelSaoGoncaloM),
  lagoa: String(c.nivelLagoaM),
  chuva: String(c.chuvaPrevistaMm),
});

function PlanoPage() {
  const busca = Route.useSearch();
  const navigate = Route.useNavigate();
  const queryClient = useQueryClient();

  // "informada" é o que o gestor calculou. O servidor devolve os 5 níveis numa resposta só:
  // trocar de nível para comparar só muda o que aparece, sem chamar o servidor de novo.
  const informada = consultaDaBusca(busca);
  const consulta = informada;
  const nivelInformado = informada ? nivelDe(informada.aviso) : undefined;

  const [form, setForm] = useState(() =>
    informada
      ? formDaConsulta(informada)
      : { data: DATA_PADRAO, aviso: NIVEL_PADRAO.id, saoGoncalo: "", lagoa: "", chuva: "" },
  );
  const [erro, setErro] = useState("");

  // Com consulta no endereço: guarda (inclui o nível em comparação). Sem consulta: restaura a última.
  // Fica num efeito porque o localStorage só existe no navegador (a página também é gerada no servidor).
  useEffect(() => {
    if (informada) {
      salvarConsulta(busca);
      return;
    }
    const salva = lerConsultaSalva();
    if (salva) {
      const c = consultaDaBusca(salva);
      if (c) setForm(formDaConsulta(c));
      void navigate({ to: ".", search: salva, replace: true });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- reage só a mudanças do endereço
  }, [busca]);

  const materiais = useQuery(materiaisQuery);
  const previsao = useQuery(previsaoQuery(consulta));
  const plano = previsao.data?.plano;

  // Nível mais provável: o do aviso, ou um mais grave se a previsão pela água indicar (regra do servidor).
  const nivelMaisProvavel = plano ? nivelDe(plano.nivelMaisProvavel) : nivelInformado;
  // PREVISÃO PRINCIPAL: casas e compras pelo nível da água e pela chuva informados (servidor).
  const prev = plano?.previsao ?? null;
  // O que aparece nas tabelas: a previsão (padrão) ou um nível clicado para comparar.
  const mostrandoPrevisao = prev !== null && busca.nivel === undefined;
  const nivel = informada
    ? (nivelDe(busca.nivel) ?? (prev ? nivelDe(prev.nivelEquivalente) : nivelMaisProvavel))
    : undefined;
  const planoNivel = plano?.niveis.find((x) => x.id === nivel?.id);
  const itensAbrigo = useMemo(
    () => (mostrandoPrevisao && prev ? prev.abrigo : (planoNivel?.abrigo ?? [])),
    [mostrandoPrevisao, prev, planoNivel],
  );
  const itensFamilias = useMemo(
    () => (mostrandoPrevisao && prev ? prev.familias : (planoNivel?.familias ?? [])),
    [mostrandoPrevisao, prev, planoNivel],
  );
  const dadosNivel = (id: NivelId) => {
    const doServidor = plano?.niveis.find((x) => x.id === id);
    const base = nivelDe(id)!;
    return {
      casas: doServidor?.casas ?? base.casas,
      pessoas: doServidor?.pessoasEmAbrigos ?? base.pessoas,
    };
  };

  const linhasAbrigo = useMemo(
    () => cruzarPrevisaoComEstoque(itensAbrigo, materiais.data ?? []),
    [itensAbrigo, materiais.data],
  );
  const linhasFamilias = useMemo(
    () => cruzarPrevisaoComEstoque(itensFamilias, materiais.data ?? []),
    [itensFamilias, materiais.data],
  );
  const totalLinhas = linhasAbrigo.length + linhasFamilias.length;
  const comFalta = [...linhasAbrigo, ...linhasFamilias].filter((l) => l.falta > 0).length;
  const carregando = previsao.isPending || materiais.isPending;
  const gerarAvisos = useGerarAvisos();

  function calcular(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault();
    const saoGoncalo = comoNumero(form.saoGoncalo);
    const lagoa = comoNumero(form.lagoa);
    const chuva = comoNumero(form.chuva);
    if (!FORMATO_DATA.test(form.data)) return setErro("Informe a data prevista.");
    if (
      saoGoncalo === null ||
      lagoa === null ||
      chuva === null ||
      saoGoncalo < 0 ||
      lagoa < 0 ||
      chuva < 0
    ) {
      return setErro(
        "Preencha os níveis do São Gonçalo e da Lagoa e a chuva prevista com números a partir de zero.",
      );
    }
    setErro("");
    const nova: ConsultaPrevisao = {
      data: form.data,
      aviso: form.aviso,
      nivelSaoGoncaloM: saoGoncalo,
      nivelLagoaM: lagoa,
      chuvaPrevistaMm: chuva,
    };
    // Calcular de novo com os mesmos dados refaz o pedido ao servidor.
    void queryClient.invalidateQueries({ queryKey: previsaoQuery(nova).queryKey, exact: true });
    void navigate({
      to: ".",
      search: { data: nova.data, aviso: nova.aviso, saoGoncalo, lagoa, chuva },
      replace: true,
    });
  }

  return (
    <main className="mx-auto grid max-w-6xl grid-cols-1 gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">Plano de Enchente e Compras</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Informe a situação prevista e calcule para ver os materiais necessários e quanto falta
          comprar.
        </p>
      </div>

      <section aria-labelledby="titulo-consulta" className={cartao}>
        <h2 id="titulo-consulta" className="text-lg font-bold">
          Consulta de previsão
        </h2>
        <form onSubmit={calcular} className="mt-4 grid gap-4" noValidate>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            <div className="grid gap-1.5">
              <Label htmlFor="tipo-ocorrencia">Tipo de ocorrência</Label>
              <Input id="tipo-ocorrencia" value="Enchente" readOnly className="bg-secondary" />
            </div>
            <div className="grid gap-1.5">
              <Label htmlFor="data-prevista">Data prevista</Label>
              <Input
                id="data-prevista"
                type="date"
                value={form.data}
                onChange={(e) => setForm((f) => ({ ...f, data: e.target.value }))}
              />
            </div>
            <div className="grid gap-1.5">
              <Label htmlFor="aviso-referencia">Nível de resposta / Aviso de referência</Label>
              <Select
                value={form.aviso}
                onValueChange={(valor) => {
                  const escolhido = nivelDe(valor);
                  if (escolhido) setForm((f) => ({ ...f, aviso: escolhido.id }));
                }}
              >
                <SelectTrigger id="aviso-referencia">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {NIVEIS.map((op) => (
                    <SelectItem key={op.id} value={op.id}>
                      {rotuloCompleto(op)}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="grid gap-1.5">
              <Label htmlFor="nivel-sao-goncalo">Nível do Canal São Gonçalo (m)</Label>
              <Input
                id="nivel-sao-goncalo"
                type="number"
                inputMode="decimal"
                min="0"
                step="any"
                placeholder="ex.: 2,1"
                value={form.saoGoncalo}
                onChange={(e) => setForm((f) => ({ ...f, saoGoncalo: e.target.value }))}
              />
            </div>
            <div className="grid gap-1.5">
              <Label htmlFor="nivel-lagoa">Nível da Lagoa dos Patos (m)</Label>
              <Input
                id="nivel-lagoa"
                type="number"
                inputMode="decimal"
                min="0"
                step="any"
                placeholder="ex.: 1,8"
                value={form.lagoa}
                onChange={(e) => setForm((f) => ({ ...f, lagoa: e.target.value }))}
              />
            </div>
            <div className="grid gap-1.5">
              <Label htmlFor="chuva-prevista">Chuva prevista (mm)</Label>
              <Input
                id="chuva-prevista"
                type="number"
                inputMode="decimal"
                min="0"
                step="any"
                placeholder="ex.: 75"
                value={form.chuva}
                onChange={(e) => setForm((f) => ({ ...f, chuva: e.target.value }))}
              />
            </div>
          </div>
          {erro && (
            <p
              role="alert"
              className="rounded-md bg-alert-soft px-3 py-2 text-sm font-semibold text-alert-strong"
            >
              {erro}
            </p>
          )}
          <div>
            <Button
              type="submit"
              size="lg"
              className="w-full sm:w-auto"
              disabled={previsao.isFetching}
            >
              {previsao.isFetching ? "Calculando…" : "Calcular Previsão e Materiais"}
            </Button>
          </div>
        </form>
      </section>

      {!informada || !nivel || !nivelInformado || !nivelMaisProvavel || !consulta ? (
        <p className="rounded-lg border border-dashed border-border bg-secondary px-4 py-6 text-center text-sm text-muted-foreground">
          Preencha a consulta acima e clique em "Calcular Previsão e Materiais" para ver os níveis
          de resposta e os materiais necessários.
        </p>
      ) : (
        <>
          {prev && (
            <section aria-labelledby="titulo-previsao" className={cartao}>
              <div className="flex flex-wrap items-start justify-between gap-3">
                <div>
                  <h2 id="titulo-previsao" className="text-lg font-bold">
                    Previsão pelo nível da água
                  </h2>
                  <p className="mt-1 text-sm text-muted-foreground">
                    {prev.base === "aviso"
                      ? `Sem nível de água informado: casas do nível do aviso (${rotuloCompleto(nivelInformado)}).`
                      : `${prev.base === "sao_goncalo" ? "Canal São Gonçalo" : "Lagoa dos Patos"} a ${n.format(prev.nivelAguaM ?? 0)} m: casas atingidas por uma reta entre o nível sem casas alagadas e o pico de 2024 (10.680 casas), no mapa de cotas de Pelotas. Chuva de ${n.format(consulta.chuvaPrevistaMm)} mm: ${prev.dias} dias de atendimento.`}
                  </p>
                </div>
                {!mostrandoPrevisao && (
                  <Button
                    variant="outline"
                    onClick={() =>
                      navigate({
                        to: ".",
                        // Tira o nível do endereço: sem ele, as tabelas voltam para a previsão.
                        search: (p) => {
                          const resto = { ...p };
                          delete resto.nivel;
                          return resto;
                        },
                        replace: true,
                      })
                    }
                  >
                    Ver lista da previsão
                  </Button>
                )}
              </div>
              <dl className="mt-4 grid gap-3 sm:grid-cols-3 lg:grid-cols-6">
                {[
                  [
                    "Casas atingidas",
                    n.format(prev.casas),
                    `faixa ${n.format(prev.casasMin)} a ${n.format(prev.casasMax)}`,
                  ],
                  [
                    "Pessoas atingidas",
                    n.format(prev.pessoasAtingidas),
                    "2,48 por casa (Censo 2022)",
                  ],
                  ["Pessoas em abrigos", n.format(prev.pessoasEmAbrigos), "proporção de 2024"],
                  ["Famílias atendidas", n.format(prev.familiasAtendidas), "proporção de 2024"],
                  ["Fora de casa", n.format(prev.pessoasForaDeCasa), "proporção de 2024"],
                  ["Dias de atendimento", String(prev.dias), "pela chuva prevista"],
                ].map(([rotulo, valor, nota]) => (
                  <div key={rotulo} className="rounded-md bg-secondary p-3">
                    <dt className="text-xs text-muted-foreground">{rotulo}</dt>
                    <dd className="text-xl font-bold tabular-nums">{valor}</dd>
                    <dd className="text-xs text-muted-foreground">{nota}</dd>
                  </div>
                ))}
              </dl>
              {prev.danos && (
                // Modelo treinado: casas DANIFICADAS pela chuva (define a reposição de limpeza e roupa de cama).
                <div className="mt-4 rounded-md border border-analysis/20 bg-analysis-soft p-4 text-sm text-analysis">
                  <h3 className="font-semibold">
                    Modelo treinado ({prev.danos.modelo}): casas danificadas pela chuva
                  </h3>
                  <p className="mt-1">
                    <span className="text-xl font-bold tabular-nums">
                      {n.format(prev.danos.casas)}
                    </span>{" "}
                    casas danificadas ou destruídas (faixa de 10–90%:{" "}
                    {n.format(prev.danos.casasMin)} a {n.format(prev.danos.casasMax)}), com{" "}
                    {n.format(prev.danos.pessoas)} pessoas. Base da reposição: kit de limpeza por
                    casa; lençol, cobertor e travesseiro por pessoa.
                  </p>
                  {prev.danos.eventosParecidos.length > 0 && (
                    <>
                      <p className="mt-2 font-semibold">
                        Inundações parecidas no passado (Sul do Brasil):
                      </p>
                      <ul className="mt-1 list-disc pl-5">
                        {prev.danos.eventosParecidos.map((e) => (
                          <li key={`${e.municipio}-${e.data}`}>
                            {e.municipio}/{e.uf}, {dataPorExtenso(e.data)}: {n.format(e.casas)}{" "}
                            casas danificadas com {n.format(e.chuva3dMm)} mm em 3 dias
                          </li>
                        ))}
                      </ul>
                    </>
                  )}
                </div>
              )}
            </section>
          )}

          <section aria-labelledby="titulo-nivel" className={cartao}>
            <h2 id="titulo-nivel" className="text-lg font-bold">
              Níveis de resposta (cenários do mapa)
            </h2>
            <p className="mt-1 text-sm text-muted-foreground">
              {prev
                ? `A previsão equivale ao nível ${rotuloCompleto(nivelDe(prev.nivelEquivalente) ?? nivelInformado)}. Clique num nível para comparar a lista com o cenário do mapa.`
                : "O nível mais provável já vem selecionado. Clique em outro para comparar cenários."}
            </p>
            {nivelMaisProvavel.id !== nivelInformado.id && (
              <p className="mt-3 rounded-md bg-alert-soft px-3 py-2 text-sm font-semibold text-alert-strong">
                O nível da água informado indica um cenário mais grave que o aviso{" "}
                {rotuloCompleto(nivelInformado)}: o nível mais provável passou a ser{" "}
                {rotuloCompleto(nivelMaisProvavel)}.
              </p>
            )}
            <div
              role="radiogroup"
              aria-labelledby="titulo-nivel"
              className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-5"
            >
              {NIVEIS.map((op) => {
                const ativo = !mostrandoPrevisao && op.id === nivel.id;
                const doFormulario = op.id === nivelInformado.id;
                const maisProvavel = op.id === nivelMaisProvavel.id;
                const dados = dadosNivel(op.id);
                return (
                  <button
                    key={op.id}
                    type="button"
                    role="radio"
                    aria-checked={ativo}
                    onClick={() =>
                      navigate({
                        to: ".",
                        search: (prev) => ({ ...prev, nivel: op.id }),
                        replace: true,
                      })
                    }
                    className={`cursor-pointer overflow-hidden rounded-md border text-left transition-colors focus-visible:ring-3 focus-visible:ring-ring focus-visible:outline-hidden ${
                      ativo
                        ? "border-foreground bg-secondary"
                        : "border-border bg-card hover:bg-secondary"
                    }`}
                  >
                    <span className={`block h-2 ${COR_NIVEL[op.id]}`} />
                    <span className="block p-3">
                      <span className="flex flex-wrap items-center justify-between gap-2">
                        <span className="font-bold">{op.rotulo}</span>
                        {ativo && (
                          <span className="rounded-full bg-foreground px-2 py-0.5 text-xs font-semibold text-background">
                            Selecionado
                          </span>
                        )}
                      </span>
                      {(maisProvavel || doFormulario) && (
                        <span className="mt-1 flex flex-wrap gap-1">
                          {maisProvavel && (
                            <span className="rounded-full bg-primary px-2 py-0.5 text-xs font-semibold text-primary-foreground">
                              Mais provável
                            </span>
                          )}
                          {doFormulario && (
                            <span className="rounded-full border border-border px-2 py-0.5 text-xs font-semibold text-muted-foreground">
                              Aviso informado
                            </span>
                          )}
                        </span>
                      )}
                      <span className="mt-1 block text-sm text-muted-foreground tabular-nums">
                        {n.format(dados.casas)} casas
                        <br />
                        {n.format(dados.pessoas)} pessoas em abrigos
                      </span>
                    </span>
                  </button>
                );
              })}
            </div>
            {!mostrandoPrevisao && (
              <p className="mt-3 text-sm text-muted-foreground">
                Mostrando o cenário {rotuloCompleto(nivel)}.
                {prev ? ' Para voltar à previsão, clique em "Ver lista da previsão".' : ""}
              </p>
            )}
          </section>

          <AvisoGestor />

          <section aria-labelledby="titulo-plano" className={cartao}>
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h2 id="titulo-plano" className="text-lg font-bold">
                  {mostrandoPrevisao
                    ? "Materiais necessários pela previsão"
                    : `Materiais necessários no cenário ${nivel.rotulo}`}
                </h2>
                <p className="mt-1 text-sm text-muted-foreground">
                  {previsao.data ? ORIGEM[previsao.data.origem] : "Consultando a previsão…"}
                </p>
              </div>
              {!carregando && (
                <div className="flex flex-col items-end gap-2">
                  <p
                    className={`rounded-md px-3 py-2 text-sm font-semibold ${
                      comFalta > 0
                        ? "bg-alert-soft text-alert-strong"
                        : "bg-success-soft text-success"
                    }`}
                  >
                    {totalLinhas === 0
                      ? "Nenhum material a comprar neste nível"
                      : comFalta > 0
                        ? `${comFalta} de ${totalLinhas} materiais com falta`
                        : "Estoque cobre todos os materiais"}
                  </p>
                  {comFalta > 0 && plano && (
                    // Cada material com falta vira um aviso de compra na aba Estoque
                    // (POST /avisos/ia-local no back de estoque). O gestor decide a compra lá.
                    <Button
                      variant="outline"
                      disabled={gerarAvisos.isPending}
                      onClick={() =>
                        gerarAvisos.mutate(
                          montarSugestoesDeCompra(
                            plano,
                            nivel.id,
                            materiais.data ?? [],
                            consulta.data,
                            mostrandoPrevisao ? [...prev.abrigo, ...prev.familias] : undefined,
                          ),
                        )
                      }
                    >
                      {gerarAvisos.isPending ? "Gerando avisos…" : "Gerar avisos de compra"}
                    </Button>
                  )}
                </div>
              )}
            </div>

            <dl
              aria-label="Parâmetros consultados"
              className="mt-4 grid gap-3 rounded-md bg-secondary p-4 text-sm sm:grid-cols-2 lg:grid-cols-4"
            >
              {[
                ["Data", dataPorExtenso(consulta.data)],
                ["Canal São Gonçalo", `${n.format(consulta.nivelSaoGoncaloM)} m`],
                ["Lagoa dos Patos", `${n.format(consulta.nivelLagoaM)} m`],
                ["Chuva prevista", `${n.format(consulta.chuvaPrevistaMm)} mm`],
              ].map(([rotulo, valor]) => (
                <div key={rotulo}>
                  <dt className="text-muted-foreground">{rotulo}</dt>
                  <dd className="font-bold tabular-nums">{valor}</dd>
                </div>
              ))}
            </dl>

            <div className="mt-4 rounded-md border border-analysis/20 bg-analysis-soft px-4 py-3 text-sm text-analysis">
              <h3 className="font-semibold">Explicação do cenário</h3>
              <p className="mt-1">
                {mostrandoPrevisao
                  ? `Previsão para os dados informados: ${n.format(prev.casas)} casas atingidas (faixa ${n.format(prev.casasMin)} a ${n.format(prev.casasMax)}), ${n.format(prev.pessoasEmAbrigos)} pessoas em abrigos e ${n.format(prev.familiasAtendidas)} famílias atendidas por ${prev.dias} dias. Mudar o nível da água ou a chuva muda a lista.`
                  : nivel.id === "verde"
                    ? "Nível verde (normalidade): nenhuma casa na área alagada, nada a comprar."
                    : `Enchente no nível ${rotuloCompleto(nivel)}${planoNivel?.cenario ? ` (${planoNivel.cenario})` : ""}: ${n.format(dadosNivel(nivel.id).casas)} casas na área alagada e ${n.format(dadosNivel(nivel.id).pessoas)} pessoas em abrigos. As tabelas mostram o que montar nos abrigos e o que entregar às famílias atingidas, o saldo atual do estoque e quanto falta comprar.`}
              </p>
            </div>

            {carregando ? (
              <p className="mt-4 text-sm text-muted-foreground">Carregando previsão e estoque…</p>
            ) : (
              <>
                <TabelaMateriais
                  titulo="Para os abrigos"
                  descricao="Montagem dos abrigos: colchão e lanche por pessoa; o resto proporcional às compras de Pelotas em 2024."
                  linhas={linhasAbrigo}
                />
                <TabelaMateriais
                  titulo="Para as famílias atingidas"
                  descricao="Entrega às famílias: cesta, kit de higiene, água e kit de limpeza por família; roupa de cama por pessoa fora de casa; fralda por bebê."
                  linhas={linhasFamilias}
                />
              </>
            )}
            <p className="mt-4 text-sm text-muted-foreground">
              "Falta comprar" é a diferença entre o necessário e o saldo atual. É uma sugestão: a
              decisão final de compra é sempre do gestor.
            </p>
          </section>
        </>
      )}
    </main>
  );
}

/** Uma das duas listas do nível (abrigos ou famílias), cruzada com o estoque. */
function TabelaMateriais({
  titulo,
  descricao,
  linhas,
}: {
  titulo: string;
  descricao: string;
  linhas: LinhaPlano[];
}) {
  return (
    <div className="mt-6">
      <h3 className="font-semibold">{titulo}</h3>
      <p className="mt-1 text-sm text-muted-foreground">{descricao}</p>
      {linhas.length === 0 ? (
        <p className="mt-3 text-sm text-muted-foreground">Nada a comprar neste nível.</p>
      ) : (
        <Table className="mt-2">
          <TableHeader>
            <TableRow>
              <TableHead>Material</TableHead>
              <TableHead>Unidade</TableHead>
              <TableHead className="text-right">Necessário</TableHead>
              <TableHead className="text-right">Saldo em estoque</TableHead>
              <TableHead className="text-right">Falta comprar</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {linhas.map((l) => (
              <TableRow key={l.chave}>
                <TableCell className="font-medium">
                  {l.rotulo}
                  {!l.cadastrado && (
                    <span className="block text-xs font-normal text-muted-foreground">
                      Não cadastrado no estoque
                    </span>
                  )}
                </TableCell>
                <TableCell className="text-muted-foreground">{l.unidade}</TableCell>
                <TableCell className="text-right tabular-nums">{n.format(l.necessario)}</TableCell>
                <TableCell className="text-right tabular-nums">{n.format(l.saldo)}</TableCell>
                <TableCell className="text-right tabular-nums">
                  {l.falta > 0 ? (
                    <span className="inline-block rounded-md bg-alert-soft px-2 py-1 font-bold text-alert-strong">
                      {n.format(l.falta)}
                    </span>
                  ) : (
                    <span className="text-success">Coberto</span>
                  )}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}
    </div>
  );
}
