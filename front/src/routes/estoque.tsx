import { createFileRoute } from "@tanstack/react-router";

import { AvisosAbertos } from "@/components/supri/avisos";
import { FormularioMaterial, TabelaEstoque } from "@/components/supri/estoque";
import { ImportarNotaFiscal } from "@/components/supri/nota-fiscal";

const titulo = "Estoque, Avisos e Notas Fiscais · S.U.P.R.I.";
const descricao =
  "Estoque da Defesa Civil de Pelotas: avisos de compra abertos, ajustes rápidos e entrada por nota fiscal.";

export const Route = createFileRoute("/estoque")({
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
  component: EstoquePage,
});

function EstoquePage() {
  return (
    <main className="mx-auto grid max-w-6xl grid-cols-1 gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <h1 className="text-2xl font-bold tracking-tight">Estoque, Avisos e Notas Fiscais</h1>

      <AvisosAbertos />

      <section aria-labelledby="titulo-estoque" className="rounded-lg border border-border bg-card p-4 shadow-card sm:p-6">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 id="titulo-estoque" className="text-lg font-bold">
              Estoque
            </h2>
            <p className="mt-1 text-sm text-muted-foreground">
              Itens em destaque estão no estoque mínimo ou abaixo dele.
            </p>
          </div>
          <ImportarNotaFiscal />
        </div>
        <div className="mt-4 grid gap-5">
          <FormularioMaterial />
          <TabelaEstoque />
        </div>
      </section>
    </main>
  );
}
