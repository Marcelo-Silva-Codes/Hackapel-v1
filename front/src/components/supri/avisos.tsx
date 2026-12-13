import { useQuery } from "@tanstack/react-query";
import { BellRing, Check } from "lucide-react";

import { Button } from "@/components/ui/button";
import { avisosQuery, useResolverAviso } from "@/hooks/use-supri";
import { rotuloMaterial } from "@/lib/supri/dominio";

const n = new Intl.NumberFormat("pt-BR");

export function AvisosAbertos() {
  const avisos = useQuery(avisosQuery);
  const resolver = useResolverAviso();
  const lista = avisos.data ?? [];

  return (
    <section aria-labelledby="titulo-avisos" className="rounded-lg border border-border bg-card p-4 shadow-card sm:p-6">
      <div className="flex items-center gap-2">
        <BellRing className="size-5 shrink-0 text-primary" aria-hidden="true" />
        <h2 id="titulo-avisos" className="text-lg font-bold">
          Avisos de compra abertos
        </h2>
        {lista.length > 0 && (
          <span className="rounded-full bg-primary px-2 py-0.5 text-xs font-bold text-primary-foreground">
            {lista.length}
          </span>
        )}
      </div>
      <p className="mt-1 text-sm text-muted-foreground">
        Sugestões de reposição. A decisão final de compra é sempre do gestor.
      </p>

      {avisos.isPending ? (
        <p className="mt-4 text-sm text-muted-foreground">Carregando avisos…</p>
      ) : lista.length === 0 ? (
        <p className="mt-4 rounded-md bg-success-soft px-4 py-3 text-sm text-success">
          Nenhum aviso de compra aberto no momento.
        </p>
      ) : (
        <ul className="mt-4 grid gap-3 md:grid-cols-2">
          {lista.map((a) => (
            <li key={a.id} className="flex flex-col gap-3 rounded-md border border-primary/30 bg-alert-soft p-4">
              <div>
                <p className="font-semibold">{rotuloMaterial(a.materialNome)}</p>
                {a.mensagem && <p className="mt-1 text-sm text-muted-foreground">{a.mensagem}</p>}
              </div>
              <dl className="grid grid-cols-2 gap-2 text-sm">
                <div>
                  <dt className="text-muted-foreground">Quantidade sugerida</dt>
                  <dd className="text-lg font-bold text-alert-strong tabular-nums">{n.format(a.quantidadeSugerida)}</dd>
                </div>
                <div>
                  <dt className="text-muted-foreground">Faixa (mín. – máx.)</dt>
                  <dd className="text-lg font-semibold tabular-nums">
                    {n.format(a.faixaMinima)} – {n.format(a.faixaMaxima)}
                  </dd>
                </div>
              </dl>
              <Button
                className="self-start font-semibold"
                disabled={resolver.isPending}
                onClick={() => resolver.mutate(a.id)}
                aria-label={`Compra Feita / Resolver: ${rotuloMaterial(a.materialNome)}`}
              >
                <Check aria-hidden="true" />
                Compra Feita / Resolver
              </Button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
