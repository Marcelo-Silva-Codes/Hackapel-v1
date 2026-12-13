import { queryOptions, skipToken, useMutation, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";

import {
  confirmarNota,
  definirSaldoMaterial,
  listarAvisosAbertos,
  listarMateriais,
  mensagemDeErro,
  movimentarMaterial,
  preverAntecipada,
  resolverAviso,
  salvarMaterial,
  type Aviso,
  type ItemNota,
  type NovoMaterial,
} from "@/lib/supri/api";
import { aplicarCompra, aplicarEntradaNota, saldoAposAjuste, type ConsultaPrevisao } from "@/lib/supri/dominio";

export const materiaisQuery = queryOptions({ queryKey: ["materiais"], queryFn: listarMateriais });
export const avisosQuery = queryOptions({ queryKey: ["avisos"], queryFn: listarAvisosAbertos });
/** Só consulta depois que o gestor calcula: sem consulta, nada é pedido. */
export const previsaoQuery = (consulta: ConsultaPrevisao | null) =>
  queryOptions({
    queryKey: ["previsao", consulta],
    queryFn: consulta ? () => preverAntecipada(consulta) : skipToken,
  });

/**
 * Toda alteração de estoque ou nota recarrega materiais e avisos abertos.
 * `naTela` aplica a mudança na interface na hora, antes da resposta do servidor.
 */
function useAlteracao<T>(
  acao: (entrada: T) => Promise<void>,
  sucesso?: string,
  naTela?: (queryClient: QueryClient, entrada: T) => void,
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: acao,
    onMutate: async (entrada: T) => {
      if (!naTela) return;
      await Promise.all([
        queryClient.cancelQueries({ queryKey: materiaisQuery.queryKey }),
        queryClient.cancelQueries({ queryKey: avisosQuery.queryKey }),
      ]);
      naTela(queryClient, entrada);
    },
    onSuccess: () => {
      if (sucesso) toast.success(sucesso);
    },
    onError: (e) => toast.error(mensagemDeErro(e)),
    onSettled: () => {
      // Com cliques em sequência, só a última alteração recarrega, para não desfazer as outras na tela.
      if (queryClient.isMutating() > 1) return;
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: materiaisQuery.queryKey }),
        queryClient.invalidateQueries({ queryKey: avisosQuery.queryKey }),
      ]);
    },
  });
}

export const useResolverAviso = () =>
  useAlteracao(
    (aviso: Aviso) => resolverAviso(aviso),
    "Compra registrada: aviso resolvido e estoque atualizado.",
    (queryClient, aviso) => {
      queryClient.setQueryData(avisosQuery.queryKey, (lista) => lista?.filter((a) => a.id !== aviso.id));
      queryClient.setQueryData(
        materiaisQuery.queryKey,
        (lista) => lista && aplicarCompra(lista, aviso.materialNome, aviso.quantidadeSugerida),
      );
    },
  );
export const useMovimentar = () =>
  useAlteracao(
    ({ id, delta }: { id: string; delta: number }) => movimentarMaterial(id, delta),
    undefined,
    (queryClient, { id, delta }) => {
      queryClient.setQueryData(materiaisQuery.queryKey, (lista) =>
        lista?.map((m) => (m.id === id ? { ...m, quantidadeAtual: saldoAposAjuste(m.quantidadeAtual, delta) } : m)),
      );
    },
  );
/** Saldo digitado no ajuste rápido: substitui o saldo do material pelo valor exato. */
export const useDefinirSaldo = () =>
  useAlteracao(
    ({ id, quantidade }: { id: string; quantidade: number }) => definirSaldoMaterial(id, quantidade),
    undefined,
    (queryClient, { id, quantidade }) => {
      queryClient.setQueryData(materiaisQuery.queryKey, (lista) =>
        lista?.map((m) => (m.id === id ? { ...m, quantidadeAtual: Math.max(0, quantidade) } : m)),
      );
    },
  );
export const useSalvarMaterial = () => useAlteracao((m: NovoMaterial) => salvarMaterial(m), "Material salvo.");
export const useConfirmarNota = () =>
  useAlteracao(
    (itens: ItemNota[]) => confirmarNota(itens),
    "Entrada registrada no estoque.",
    (queryClient, itens) => {
      queryClient.setQueryData(
        materiaisQuery.queryKey,
        (lista) => lista && aplicarEntradaNota(lista, itens, (chave) => `nota-${chave}`),
      );
    },
  );
