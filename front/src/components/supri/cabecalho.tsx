import { Link } from "@tanstack/react-router";
import { WifiOff } from "lucide-react";

import { useModoLocal } from "@/hooks/use-supri";

const aba = "border-b-2 px-3 py-3 text-sm font-semibold whitespace-nowrap transition-colors";
const ativa = { className: "border-primary text-foreground" };
const inativa = { className: "border-transparent text-muted-foreground hover:text-foreground" };

export function Marca() {
  return (
    <svg viewBox="0 0 32 32" className="size-10 shrink-0" aria-hidden="true">
      <rect width="32" height="32" rx="7" className="fill-analysis" />
      <path d="M9 8h14v9H9z" fill="none" strokeWidth="2" strokeLinejoin="round" className="stroke-analysis-foreground" />
      <path d="M13 8v4h6V8" fill="none" strokeWidth="2" className="stroke-analysis-foreground" />
      <path
        d="M5 22c2.2-2 4.4-2 6.6 0s4.4 2 6.6 0 4.4-2 6.6 0"
        fill="none"
        strokeWidth="2.4"
        strokeLinecap="round"
        className="stroke-primary"
      />
      <path
        d="M7 26.5c2-1.6 4-1.6 6 0s4 1.6 6 0 4-1.6 6 0"
        fill="none"
        strokeWidth="2"
        strokeLinecap="round"
        className="stroke-prevention"
      />
    </svg>
  );
}

export function Cabecalho() {
  const modoLocal = useModoLocal();
  return (
    <header className="border-b border-border bg-card">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <div className="flex items-center gap-3 pt-4 pb-2">
          <Marca />
          <div className="min-w-0">
            <p className="text-lg leading-tight font-bold tracking-tight">S.U.P.R.I.</p>
            <p className="text-xs text-muted-foreground sm:text-sm">
              Sistema Unificado de Previsão, Resguardo e Insumos · Defesa Civil de Pelotas
            </p>
          </div>
        </div>
        <nav aria-label="Abas principais" className="-mb-px flex gap-1 overflow-x-auto">
          <Link
            to="/"
            activeOptions={{ exact: true, includeSearch: false }}
            className={aba}
            activeProps={ativa}
            inactiveProps={inativa}
          >
            Plano de Enchente e Compras
          </Link>
          <Link to="/estoque" className={aba} activeProps={ativa} inactiveProps={inativa}>
            Estoque, Avisos e Notas Fiscais
          </Link>
        </nav>
      </div>
      {modoLocal && (
        <div role="status" className="border-t border-border bg-prevention-soft">
          <p className="mx-auto flex max-w-6xl items-center gap-2 px-4 py-2 text-sm sm:px-6">
            <WifiOff className="size-4 shrink-0" aria-hidden="true" />
            Servidor indisponível: usando dados locais de demonstração. As alterações não ficam salvas.
          </p>
        </div>
      )}
    </header>
  );
}

export function AvisoGestor({ className = "" }: { className?: string }) {
  return (
    <p className={`rounded-md border border-analysis/20 bg-analysis-soft px-4 py-3 text-sm text-analysis ${className}`}>
      <strong className="font-semibold">Transparência:</strong> os números são uma previsão de apoio. A decisão
      final de compra é sempre do gestor.
    </p>
  );
}
