import { useQuery, useQueryClient } from "@tanstack/react-query";
import { createFileRoute } from "@tanstack/react-router";
import { useMemo, useState, type FormEvent } from "react";

import { AvisoGestor } from "@/components/supri/cabecalho";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { materiaisQuery, previsaoQuery } from "@/hooks/use-supri";
import {
  NIVEIS,
  NIVEL_PADRAO,
  comoNumero,
  cruzarPrevisaoComEstoque,
  rotuloCompleto,
  type ConsultaPrevisao,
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
  const medida = (v: unknown) => (typeof v === "number" && Number.isFinite(v) && v >= 0 ? v : undefined);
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
  local: "Previsão do modelo para este nível.",
  formato: "Previsão do modelo para este nível.",
} as const;

const cartao = "rounded-lg border border-border bg-card p-4 shadow-card sm:p-6";

function PlanoPage() {
  const busca = Route.useSearch();
  const navigate = Route.useNavigate();
  const queryClient = useQueryClient();

  // "informada" é o que o gestor calculou; "consulta" troca o nível quando ele compara outro cenário.
  const informada = consultaDaBusca(busca);
  const nivelInformado = informada ? nivelDe(informada.aviso) : undefined;
  const nivel = informada ? (nivelDe(busca.nivel) ?? nivelInformado) : undefined;
  const consulta = informada && nivel ? { ...informada, aviso: nivel.id } : null;

  const [form, setForm] = useState(() => ({
    data: informada?.data ?? DATA_PADRAO,
    aviso: informada?.aviso ?? NIVEL_PADRAO.id,
    saoGoncalo: informada ? String(informada.nivelSaoGoncaloM) : "",
    lagoa: informada ? String(informada.nivelLagoaM) : "",
    chuva: informada ? String(informada.chuvaPrevistaMm) : "",
  }));
  const [erro, setErro] = useState("");

  const materiais = useQuery(materiaisQuery);
  const previsao = useQuery(previsaoQuery(consulta));
  const linhas = useMemo(
    () => cruzarPrevisaoComEstoque(previsao.data?.itens ?? [], materiais.data ?? []),
    [previsao.data, materiais.data],
  );
  const comFalta = linhas.filter((l) => l.falta > 0).length;
  const carregando = previsao.isPending || materiais.isPending;

  function calcular(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault();
    const saoGoncalo = comoNumero(form.saoGoncalo);
    const lagoa = comoNumero(form.lagoa);
    const chuva = comoNumero(form.chuva);
    if (!FORMATO_DATA.test(form.data)) return setErro("Informe a data prevista.");
    if (saoGoncalo === null || lagoa === null || chuva === null || saoGoncalo < 0 || lagoa < 0 || chuva < 0) {
      return setErro("Preencha os níveis do São Gonçalo e da Lagoa e a chuva prevista com números a partir de zero.");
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
          Informe a situação prevista e calcule para ver os materiais necessários e quanto falta comprar.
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
            <p role="alert" className="rounded-md bg-alert-soft px-3 py-2 text-sm font-semibold text-alert-strong">
              {erro}
            </p>
          )}
          <div>
            <Button type="submit" size="lg" className="w-full sm:w-auto" disabled={previsao.isFetching}>
              {previsao.isFetching ? "Calculando…" : "Calcular Previsão e Materiais"}
            </Button>
          </div>
        </form>
      </section>

      {!informada || !nivel || !nivelInformado || !consulta ? (
        <p className="rounded-lg border border-dashed border-border bg-secondary px-4 py-6 text-center text-sm text-muted-foreground">
          Preencha a consulta acima e clique em "Calcular Previsão e Materiais" para ver os níveis de resposta e os
          materiais necessários.
        </p>
      ) : (
        <>
          <section aria-labelledby="titulo-nivel" className={cartao}>
            <h2 id="titulo-nivel" className="text-lg font-bold">
              Níveis de resposta
            </h2>
            <p className="mt-1 text-sm text-muted-foreground">
              O nível informado na consulta já vem selecionado. Clique em outro para comparar cenários.
            </p>
            <div
              role="radiogroup"
              aria-labelledby="titulo-nivel"
              className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-5"
            >
              {NIVEIS.map((op) => {
                const ativo = op.id === nivel.id;
                const doFormulario = op.id === nivelInformado.id;
                return (
                  <button
                    key={op.id}
                    type="button"
                    role="radio"
                    aria-checked={ativo}
                    onClick={() =>
                      navigate({ to: ".", search: (prev) => ({ ...prev, nivel: op.id }), replace: true })
                    }
                    className={`cursor-pointer overflow-hidden rounded-md border text-left transition-colors focus-visible:ring-3 focus-visible:ring-ring focus-visible:outline-hidden ${
                      ativo ? "border-foreground bg-secondary" : "border-border bg-card hover:bg-secondary"
                    }`}
                  >
                    <span className={`block h-2 ${COR_NIVEL[op.id]}`} />
                    <span className="block p-3">
                      <span className="flex flex-wrap items-center justify-between gap-2">
                        <span className="font-bold">{op.rotulo}</span>
                        {ativo ? (
                          <span className="rounded-full bg-foreground px-2 py-0.5 text-xs font-semibold text-background">
                            Selecionado
                          </span>
                        ) : (
                          doFormulario && (
                            <span className="rounded-full border border-border px-2 py-0.5 text-xs font-semibold text-muted-foreground">
                              Informado
                            </span>
                          )
                        )}
                      </span>
                      <span className="mt-1 block text-sm text-muted-foreground tabular-nums">
                        {n.format(op.casas)} casas
                        <br />
                        {n.format(op.pessoas)} pessoas
                      </span>
                    </span>
                  </button>
                );
              })}
            </div>
            {nivel.id !== nivelInformado.id && (
              <p className="mt-3 text-sm text-muted-foreground">
                Comparando com o cenário {rotuloCompleto(nivel)}. A consulta informou {rotuloCompleto(nivelInformado)}.
              </p>
            )}
          </section>

          <AvisoGestor />

          <section aria-labelledby="titulo-plano" className={cartao}>
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h2 id="titulo-plano" className="text-lg font-bold">
                  Materiais necessários no nível {nivel.rotulo}
                </h2>
                <p className="mt-1 text-sm text-muted-foreground">
                  {previsao.data ? ORIGEM[previsao.data.origem] : "Consultando a previsão…"}
                </p>
              </div>
              {!carregando && (
                <p
                  className={`rounded-md px-3 py-2 text-sm font-semibold ${
                    comFalta > 0 ? "bg-alert-soft text-alert-strong" : "bg-success-soft text-success"
                  }`}
                >
                  {comFalta > 0
                    ? `${comFalta} de ${linhas.length} materiais com falta`
                    : "Estoque cobre todos os materiais"}
                </p>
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
                {previsao.data?.explicacao ??
                  `Enchente no nível de resposta ${rotuloCompleto(nivel)}: o cenário considera ${n.format(nivel.casas)} casas e ${n.format(nivel.pessoas)} pessoas. A tabela mostra a quantidade prevista de cada material para esse cenário, o saldo atual do estoque e quanto falta comprar.`}
              </p>
            </div>

            <div className="mt-4">
              {carregando ? (
                <p className="text-sm text-muted-foreground">Carregando previsão e estoque…</p>
              ) : (
                <Table>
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
            <p className="mt-4 text-sm text-muted-foreground">
              "Falta comprar" é a diferença entre o necessário e o saldo atual. É uma sugestão: a decisão final de
              compra é sempre do gestor.
            </p>
          </section>
        </>
      )}
    </main>
  );
}
