import { queryOptions, skipToken, useMutation, useQueryClient } from "@tanstack/react-query";
import { useSyncExternalStore } from "react";
import { toast } from "sonner";

import {
  assinarModoLocal,
  confirmarNota,
  lerModoLocal,
  listarAvisosAbertos,
  listarMateriais,
  mensagemDeErro,
  movimentarMaterial,
  preverAntecipada,
  registrarSugestoesDeCompra,
  resolverAviso,
  salvarMaterial,
  type ItemNota,
  type NovoMaterial,
} from "@/lib/supri/api";
import type { ConsultaPrevisao, SugestaoCompra } from "@/lib/supri/dominio";

export const materiaisQuery = queryOptions({ queryKey: ["materiais"], queryFn: listarMateriais });
export const avisosQuery = queryOptions({ queryKey: ["avisos"], queryFn: listarAvisosAbertos });
/** Só consulta depois que o gestor calcula: sem consulta, nada é pedido. */
export const previsaoQuery = (consulta: ConsultaPrevisao | null) =>
  queryOptions({
    queryKey: ["previsao", consulta],
    queryFn: consulta ? () => preverAntecipada(consulta) : skipToken,
  });

export function useModoLocal(): boolean {
  return useSyncExternalStore(assinarModoLocal, lerModoLocal, () => false);
}

/** Toda alteração de estoque ou nota recarrega materiais e avisos abertos. */
function useAlteracao<T>(acao: (entrada: T) => Promise<void>, sucesso?: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: acao,
    onSuccess: () => {
      if (sucesso) toast.success(sucesso);
    },
    onError: (e) => toast.error(mensagemDeErro(e)),
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: materiaisQuery.queryKey }),
        queryClient.invalidateQueries({ queryKey: avisosQuery.queryKey }),
      ]),
  });
}

export const useResolverAviso = () =>
  useAlteracao((id: string) => resolverAviso(id), "Aviso resolvido.");
export const useMovimentar = () =>
  useAlteracao(({ id, delta }: { id: string; delta: number }) => movimentarMaterial(id, delta));
export const useSalvarMaterial = () =>
  useAlteracao((m: NovoMaterial) => salvarMaterial(m), "Material salvo.");
export const useConfirmarNota = () =>
  useAlteracao((itens: ItemNota[]) => confirmarNota(itens), "Entrada registrada no estoque.");
/** Plano -> avisos de compra no estoque (um por material com falta). */
export const useGerarAvisos = () =>
  useAlteracao(
    (sugestoes: SugestaoCompra[]) => registrarSugestoesDeCompra(sugestoes),
    "Avisos de compra gerados. Veja na aba Estoque, Avisos e Notas Fiscais.",
  );
