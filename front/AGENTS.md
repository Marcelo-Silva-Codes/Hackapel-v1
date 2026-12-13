<!-- LOVABLE:BEGIN -->
> [!IMPORTANT]
> This project is connected to [Lovable](https://lovable.dev). Avoid rewriting
> published git history — force pushing, or rebasing/amending/squashing commits
> that are already pushed — as it rewrites history on Lovable's side and the
> user will likely lose their project history.
>
> Commits you push to the connected branch sync back to Lovable and show up in
> the editor, so keep the branch in a working state.

## What Lovable manages

Rules outside this block are the project's own. Change the pieces below in
Lovable, not by hand. With the [Lovable MCP](https://mcp.lovable.dev)
connected, `send_message` asks Lovable to do it; otherwise ask the user to
use the editor.

- **Database.** Do not add or edit `supabase/migrations/` or `drizzle/`.
  Ask Lovable to change the schema.
- **Generated files.** Do not edit a file whose header says it is automatically
  generated.
- **AI gateway.** Keep model calls on Lovable's gateway, and keep
  `LOVABLE_API_KEY` out of browser code.
- **Connectors.** Lovable provides native connectors. `list_connectors` shows
  which are enabled; `get_connector_setup_url` only returns the dashboard link. When a
  connector is enabled, calls go through the connector gateway and need
  `LOVABLE_API_KEY`. When Lovable does not provide one, users can bring their
  own key and store it in Secrets.
- **Secrets.** Lovable manages them. Do not put secret values in the repo.
<!-- LOVABLE:END -->

## Project rules
- Domain rules (response levels, forecast fallback, forecast x stock crossing) live in `src/lib/supri/dominio.ts` as pure functions with tests in `src/test/supri.test.ts`. Why: they are the rules the owner cares about and must be testable without a network.
- The user's own back-end is called from the browser in `src/lib/supri/api.ts` (base URL from `VITE_API_URL`, default `http://localhost:8080/api`), never from loaders or server functions. Why: it runs on the user's machine and is unreachable from the server.
- Every API operation goes through `comFallback`, which switches to the in-memory local store when the API does not answer with JSON. Why: the app must stay usable offline; the switch is silent (no status banner), by the owner's request.
- Stock and invoice mutations go through `useAlteracao` in `src/hooks/use-supri.ts`. Why: it reloads materials and open notices after every change.
- Quick stock adjustments and notice resolution update the query cache first (`naTela` in `useAlteracao`) using the pure helpers in `dominio.ts`; the local store uses the same helpers. Why: the screen must react instantly, with or without the server.
- `resolverAviso` sends the purchase entry (`/materiais/{id}/movimentar`) only when the balance did not rise after `PATCH /avisos/{id}/resolver`. Why: it is unknown whether the user's back-end adds the purchase itself, and it must not be counted twice.
- The forecast request body is built only by `montarPedidoPrevisao` in `dominio.ts`; the calculated query lives in the `/` URL search (form draft in local state, `nivel` = scenario being compared). Why: the body must match the user's back-end exactly and a calculated plan must be shareable by link.
- Invoice files are parsed in the browser by the pure functions in `src/lib/supri/nota-local.ts` (SheetJS loaded by dynamic import), only after `/notas-fiscais/extrair` fails or returns no items; stock entry goes through `aplicarEntradaNota` in `dominio.ts`, on screen and in the local store. Why: import must work offline and the same sum rule must apply everywhere.
