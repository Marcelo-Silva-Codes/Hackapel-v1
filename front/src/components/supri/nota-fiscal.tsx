import { useMutation } from "@tanstack/react-query";
import { FileUp, Plus, Trash2 } from "lucide-react";
import { useRef, useState } from "react";
import { toast } from "sonner";

import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useConfirmarNota } from "@/hooks/use-supri";
import { extrairNota, mensagemDeErro, type ItemNota } from "@/lib/supri/api";

interface Linha {
  chave: number;
  nome: string;
  quantidade: string;
  unidade: string;
  bruto: Record<string, unknown>;
}

export function ImportarNotaFiscal() {
  const [aberto, setAberto] = useState(false);
  const [arquivo, setArquivo] = useState<File | null>(null);
  const [linhas, setLinhas] = useState<Linha[] | null>(null);
  const [porIa, setPorIa] = useState(false);
  // Como a nota foi lida e conversões de unidade feitas pelo servidor (ex.: garrafas de 5 L -> litros).
  const [observacao, setObservacao] = useState("");
  const proxima = useRef(0);
  const confirmar = useConfirmarNota();

  const novaLinha = (item?: ItemNota): Linha => ({
    chave: proxima.current++,
    nome: item?.nome ?? "",
    quantidade: item ? String(item.quantidade) : "",
    unidade: item?.unidade ?? "UN",
    bruto: item?.bruto ?? {},
  });

  const extrair = useMutation({
    mutationFn: extrairNota,
    onSuccess: (nota) => {
      setPorIa(nota.extraidoPorIa);
      setObservacao(nota.observacao);
      setLinhas(nota.itens.length > 0 ? nota.itens.map(novaLinha) : [novaLinha()]);
    },
    onError: (e) => toast.error(mensagemDeErro(e)),
  });

  function reiniciar() {
    setArquivo(null);
    setLinhas(null);
    setPorIa(false);
    setObservacao("");
  }

  const editar = (chave: number, campo: "nome" | "quantidade" | "unidade", valor: string) =>
    setLinhas((atual) => atual?.map((l) => (l.chave === chave ? { ...l, [campo]: valor } : l)) ?? null);

  const validas = (linhas ?? []).filter((l) => l.nome.trim() !== "" && Number(l.quantidade) > 0);

  function confirmarEntrada() {
    confirmar.mutate(
      validas.map((l) => ({
        nome: l.nome,
        quantidade: Number(l.quantidade),
        unidade: l.unidade,
        bruto: l.bruto,
      })),
      {
        onSuccess: () => {
          setAberto(false);
          reiniciar();
        },
      },
    );
  }

  return (
    <Dialog
      open={aberto}
      onOpenChange={(v) => {
        setAberto(v);
        if (!v) reiniciar();
      }}
    >
      <DialogTrigger asChild>
        <Button variant="outline" className="border-analysis font-semibold text-analysis hover:bg-analysis-soft hover:text-analysis">
          <FileUp aria-hidden="true" />
          Importar Nota Fiscal
        </Button>
      </DialogTrigger>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>Importar Nota Fiscal</DialogTitle>
          <DialogDescription>
            Envie o arquivo da nota, confira os itens e confirme a entrada no estoque.
          </DialogDescription>
        </DialogHeader>

        {linhas === null ? (
          <div className="grid gap-3">
            <div className="grid gap-1.5">
              <Label htmlFor="nota-arquivo">Arquivo da nota fiscal</Label>
              <Input
                id="nota-arquivo"
                type="file"
                accept=".pdf,.xml,image/*"
                onChange={(e) => setArquivo(e.target.files?.[0] ?? null)}
              />
            </div>
            <DialogFooter>
              <Button
                disabled={!arquivo || extrair.isPending}
                onClick={() => arquivo && extrair.mutate(arquivo)}
                className="font-semibold"
              >
                {extrair.isPending ? "Lendo a nota…" : "Extrair itens"}
              </Button>
            </DialogFooter>
          </div>
        ) : (
          <div className="grid gap-4">
            {porIa ? (
              <p className="rounded-md bg-analysis-soft px-4 py-3 text-sm text-analysis">
                Itens lidos automaticamente da nota. Confira nomes e quantidades antes de confirmar.
              </p>
            ) : (
              <p className="rounded-md bg-prevention-soft px-4 py-3 text-sm">
                Não foi possível ler os itens automaticamente. Preencha ou corrija os itens abaixo e adicione o que
                faltar.
              </p>
            )}
            {observacao && (
              <p className="rounded-md border border-border px-4 py-3 text-sm text-muted-foreground">
                {observacao}
              </p>
            )}

            <ul className="grid gap-3">
              {linhas.map((l, i) => (
                <li
                  key={l.chave}
                  className="grid grid-cols-[minmax(0,1fr)_auto] items-end gap-2 rounded-md border border-border p-3 sm:grid-cols-[minmax(0,2fr)_6rem_6rem_auto]"
                >
                  <div className="col-span-2 grid gap-1 sm:col-span-1">
                    <Label htmlFor={`nota-nome-${l.chave}`}>Nome do item {i + 1}</Label>
                    <Input
                      id={`nota-nome-${l.chave}`}
                      value={l.nome}
                      onChange={(e) => editar(l.chave, "nome", e.target.value)}
                    />
                  </div>
                  <div className="grid gap-1">
                    <Label htmlFor={`nota-qtd-${l.chave}`}>Quantidade</Label>
                    <Input
                      id={`nota-qtd-${l.chave}`}
                      type="number"
                      min={0}
                      value={l.quantidade}
                      onChange={(e) => editar(l.chave, "quantidade", e.target.value)}
                    />
                  </div>
                  <div className="hidden gap-1 sm:grid">
                    <Label htmlFor={`nota-un-${l.chave}`}>Unidade</Label>
                    <Input
                      id={`nota-un-${l.chave}`}
                      value={l.unidade}
                      onChange={(e) => editar(l.chave, "unidade", e.target.value)}
                    />
                  </div>
                  <Button
                    variant="ghost"
                    size="icon"
                    aria-label={`Remover item ${i + 1}`}
                    onClick={() => setLinhas((atual) => atual?.filter((x) => x.chave !== l.chave) ?? null)}
                  >
                    <Trash2 aria-hidden="true" />
                  </Button>
                </li>
              ))}
            </ul>

            <Button
              variant="outline"
              className="justify-self-start"
              onClick={() => setLinhas((atual) => [...(atual ?? []), novaLinha()])}
            >
              <Plus aria-hidden="true" />
              Adicionar item
            </Button>

            <DialogFooter className="gap-2">
              <Button variant="ghost" onClick={reiniciar}>
                Enviar outro arquivo
              </Button>
              <Button
                disabled={validas.length === 0 || confirmar.isPending}
                onClick={confirmarEntrada}
                className="font-semibold"
              >
                Confirmar Entrada no Estoque
              </Button>
            </DialogFooter>
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}
