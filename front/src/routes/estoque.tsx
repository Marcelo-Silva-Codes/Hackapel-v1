import { createFileRoute } from "@tanstack/react-router";

import { AvisosAbertos } from "@/components/supri/avisos";
import { FormularioMaterial, TabelaEstoque } from "@/components/supri/estoque";
import { ImportarNotaFiscal } from "@/components/supri/nota-fiscal";
import { ehOrdemEstoque, type OrdemEstoque } from "@/lib/supri/dominio";

const titulo = "Estoque, Avisos e Notas Fiscais · S.U.P.R.I.";
const descricao =
  "Estoque da Defesa Civil de Pelotas: avisos de compra abertos, ajustes rápidos e entrada por nota fiscal.";

interface BuscaEstoque {
  busca?: string;
  ordem?: OrdemEstoque;
}

export const Route = createFileRoute("/estoque")({
  validateSearch: (search: Record<string, unknown>): BuscaEstoque => {
    const busca = search["busca"];
    const ordem = search["ordem"];
    return {
      ...(typeof busca === "string" && busca !== "" ? { busca } : {}),
      ...(ehOrdemEstoque(ordem) ? { ordem } : {}),
    };
  },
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
  const { busca, ordem } = Route.useSearch();
  const navigate = Route.useNavigate();

  function mudar(novo: BuscaEstoque) {
    void navigate({
      to: ".",
      replace: true,
      resetScroll: false,
      search: (anterior) => {
        const proximo: BuscaEstoque = { ...anterior, ...novo };
        if (!proximo.busca) delete proximo.busca;
        return proximo;
      },
    });
  }

  return (
    <main className="mx-auto grid max-w-6xl grid-cols-1 gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <h1 className="text-2xl font-bold tracking-tight">Estoque, Avisos e Notas Fiscais</h1>

      <AvisosAbertos />

      <section
        aria-labelledby="titulo-estoque"
        className="rounded-lg border border-border bg-card p-4 shadow-card sm:p-6"
      >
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
          <TabelaEstoque
            buscaInicial={busca ?? ""}
            ordem={ordem}
            aoMudarBusca={(texto) => mudar({ busca: texto })}
            aoMudarOrdem={(nova) => mudar({ ordem: nova })}
          />
        </div>
      </section>
    </main>
  );
}
