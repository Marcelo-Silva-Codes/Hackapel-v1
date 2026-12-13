import { useQuery } from "@tanstack/react-query";
import { Minus, Plus } from "lucide-react";
import { useState, type FormEvent } from "react";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { materiaisQuery, useMovimentar, useSalvarMaterial } from "@/hooks/use-supri";
import { estoqueBaixo, rotuloMaterial } from "@/lib/supri/dominio";

const n = new Intl.NumberFormat("pt-BR");

export function TabelaEstoque() {
  const materiais = useQuery(materiaisQuery);
  const movimentar = useMovimentar();
  const lista = materiais.data ?? [];

  if (materiais.isPending) return <p className="text-sm text-muted-foreground">Carregando estoque…</p>;
  if (lista.length === 0)
    return <p className="text-sm text-muted-foreground">Nenhum material cadastrado ainda.</p>;

  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>Material</TableHead>
          <TableHead>Unidade</TableHead>
          <TableHead className="text-right">Quantidade atual</TableHead>
          <TableHead className="text-right">Estoque mínimo</TableHead>
          <TableHead className="text-right">Ajuste rápido</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {lista.map((m) => {
          const baixo = estoqueBaixo(m);
          const rotulo = rotuloMaterial(m.nome);
          return (
            <TableRow key={m.id} className={baixo ? "bg-alert-soft hover:bg-alert-soft" : ""}>
              <TableCell className="font-medium">
                {rotulo}
                {baixo && (
                  <span className="ml-2 rounded-full bg-primary px-2 py-0.5 text-xs font-semibold whitespace-nowrap text-primary-foreground">
                    No mínimo ou abaixo
                  </span>
                )}
              </TableCell>
              <TableCell className="text-muted-foreground">{m.unidade}</TableCell>
              <TableCell className={`text-right tabular-nums ${baixo ? "font-bold text-destructive" : ""}`}>
                {n.format(m.quantidadeAtual)}
              </TableCell>
              <TableCell className="text-right tabular-nums">{n.format(m.estoqueMinimo)}</TableCell>
              <TableCell>
                <div className="flex justify-end gap-1">
                  <Button
                    variant="outline"
                    size="sm"
                    disabled={movimentar.isPending}
                    onClick={() => movimentar.mutate({ id: m.id, delta: -1 })}
                    aria-label={`Retirar 1 de ${rotulo}`}
                  >
                    <Minus aria-hidden="true" />1
                  </Button>
                  <Button
                    variant="outline"
                    size="sm"
                    disabled={movimentar.isPending}
                    onClick={() => movimentar.mutate({ id: m.id, delta: 1 })}
                    aria-label={`Adicionar 1 a ${rotulo}`}
                  >
                    <Plus aria-hidden="true" />1
                  </Button>
                </div>
              </TableCell>
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
  );
}

const VAZIO = { nome: "", unidade: "UN", quantidadeAtual: "", estoqueMinimo: "" };

export function FormularioMaterial() {
  const salvar = useSalvarMaterial();
  const [campos, setCampos] = useState(VAZIO);
  const mudar = (campo: keyof typeof VAZIO) => (e: { target: { value: string } }) =>
    setCampos((c) => ({ ...c, [campo]: e.target.value }));

  function enviar(e: FormEvent) {
    e.preventDefault();
    salvar.mutate(
      {
        nome: campos.nome.trim(),
        unidade: campos.unidade.trim(),
        quantidadeAtual: Number(campos.quantidadeAtual),
        estoqueMinimo: Number(campos.estoqueMinimo),
      },
      { onSuccess: () => setCampos(VAZIO) },
    );
  }

  return (
    <form onSubmit={enviar} className="rounded-md bg-secondary p-4">
      <h3 className="font-semibold">Cadastrar ou atualizar material</h3>
      <p className="mt-1 text-xs text-muted-foreground">
        Usar o nome de um material já cadastrado atualiza os dados dele.
      </p>
      <div className="mt-3 grid gap-3 sm:grid-cols-2 lg:grid-cols-[2fr_1fr_1fr_1fr_auto] lg:items-end">
        <div className="grid gap-1.5">
          <Label htmlFor="mat-nome">Nome</Label>
          <Input id="mat-nome" required value={campos.nome} onChange={mudar("nome")} className="bg-card" />
        </div>
        <div className="grid gap-1.5">
          <Label htmlFor="mat-unidade">Unidade</Label>
          <Input id="mat-unidade" required value={campos.unidade} onChange={mudar("unidade")} className="bg-card" />
        </div>
        <div className="grid gap-1.5">
          <Label htmlFor="mat-qtd">Quantidade atual</Label>
          <Input
            id="mat-qtd"
            type="number"
            min={0}
            required
            value={campos.quantidadeAtual}
            onChange={mudar("quantidadeAtual")}
            className="bg-card"
          />
        </div>
        <div className="grid gap-1.5">
          <Label htmlFor="mat-min">Estoque mínimo</Label>
          <Input
            id="mat-min"
            type="number"
            min={0}
            required
            value={campos.estoqueMinimo}
            onChange={mudar("estoqueMinimo")}
            className="bg-card"
          />
        </div>
        <Button type="submit" disabled={salvar.isPending} className="font-semibold">
          Salvar material
        </Button>
      </div>
    </form>
  );
}
