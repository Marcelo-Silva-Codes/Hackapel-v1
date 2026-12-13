import { useQuery } from "@tanstack/react-query";
import { Minus, Plus, Search, X } from "lucide-react";
import { useState, type FormEvent } from "react";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import {
  materiaisQuery,
  useDefinirSaldo,
  useMovimentar,
  useSalvarMaterial,
} from "@/hooks/use-supri";
import {
  ORDENS_ESTOQUE,
  ehOrdemEstoque,
  estoqueBaixo,
  filtrarEOrdenarEstoque,
  quantidadeDigitada,
  rotuloMaterial,
  type OrdemEstoque,
} from "@/lib/supri/dominio";

const n = new Intl.NumberFormat("pt-BR");

interface TabelaEstoqueProps {
  /** Busca e ordenação vêm do endereço da página, para sobreviver a recarregar e compartilhar. */
  buscaInicial: string;
  ordem: OrdemEstoque | undefined;
  aoMudarBusca: (busca: string) => void;
  aoMudarOrdem: (ordem: OrdemEstoque) => void;
}

export function TabelaEstoque({
  buscaInicial,
  ordem,
  aoMudarBusca,
  aoMudarOrdem,
}: TabelaEstoqueProps) {
  const materiais = useQuery(materiaisQuery);
  const movimentar = useMovimentar();
  const definirSaldo = useDefinirSaldo();
  // O texto fica em estado local para a digitação não depender da troca de endereço.
  const [busca, setBusca] = useState(buscaInicial);
  const todos = materiais.data ?? [];
  const lista = filtrarEOrdenarEstoque(todos, busca, ordem);

  function mudarBusca(texto: string) {
    setBusca(texto);
    aoMudarBusca(texto);
  }

  if (materiais.isPending)
    return <p className="text-sm text-muted-foreground">Carregando estoque…</p>;
  if (todos.length === 0)
    return <p className="text-sm text-muted-foreground">Nenhum material cadastrado ainda.</p>;

  return (
    <div className="grid grid-cols-1 gap-3">
      <div className="grid grid-cols-1 gap-2 sm:grid-cols-[minmax(0,1fr)_auto]">
        <div className="relative min-w-0">
          <Search
            aria-hidden="true"
            className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground"
          />
          <Input
            type="text"
            value={busca}
            onChange={(e) => mudarBusca(e.target.value)}
            placeholder="Buscar material..."
            aria-label="Buscar material"
            className="px-9"
          />
          {busca !== "" && (
            <Button
              type="button"
              variant="ghost"
              size="icon"
              onClick={() => mudarBusca("")}
              aria-label="Limpar busca"
              className="absolute top-1/2 right-1 size-7 -translate-y-1/2"
            >
              <X aria-hidden="true" />
            </Button>
          )}
        </div>
        <Select
          value={ordem ?? ""}
          onValueChange={(valor) => {
            if (ehOrdemEstoque(valor)) aoMudarOrdem(valor);
          }}
        >
          <SelectTrigger aria-label="Ordenar por" className="w-full sm:w-52">
            <SelectValue placeholder="Ordenar por..." />
          </SelectTrigger>
          <SelectContent>
            {ORDENS_ESTOQUE.map((o) => (
              <SelectItem key={o.id} value={o.id}>
                {o.rotulo}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>
      {lista.length === 0 ? (
        <p className="text-sm text-muted-foreground">
          Nenhum material encontrado para “{busca.trim()}”.
        </p>
      ) : (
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
                  <TableCell
                    className={`text-right tabular-nums ${baixo ? "font-bold text-destructive" : ""}`}
                  >
                    {n.format(m.quantidadeAtual)}
                  </TableCell>
                  <TableCell className="text-right tabular-nums">
                    {n.format(m.estoqueMinimo)}
                  </TableCell>
                  <TableCell>
                    <div className="flex flex-nowrap items-center justify-end gap-1">
                      <Button
                        variant="outline"
                        size="sm"
                        disabled={m.quantidadeAtual <= 0}
                        onClick={() => movimentar.mutate({ id: m.id, delta: -1 })}
                        aria-label={`Retirar 1 de ${rotulo}`}
                      >
                        <Minus aria-hidden="true" />1
                      </Button>
                      <Button
                        variant="outline"
                        size="sm"
                        onClick={() => movimentar.mutate({ id: m.id, delta: 1 })}
                        aria-label={`Adicionar 1 a ${rotulo}`}
                      >
                        <Plus aria-hidden="true" />1
                      </Button>
                      <DefinirSaldo
                        rotulo={rotulo}
                        aoDefinir={(quantidade) => definirSaldo.mutate({ id: m.id, quantidade })}
                      />
                    </div>
                  </TableCell>
                </TableRow>
              );
            })}
          </TableBody>
        </Table>
      )}
    </div>
  );
}

/** Campo compacto: o número digitado vira o saldo exato do material (Enter ou OK). */
function DefinirSaldo({
  rotulo,
  aoDefinir,
}: {
  rotulo: string;
  aoDefinir: (quantidade: number) => void;
}) {
  const [texto, setTexto] = useState("");
  const valor = quantidadeDigitada(texto);

  function enviar(e: FormEvent) {
    e.preventDefault();
    if (valor === null) return;
    aoDefinir(valor);
    setTexto("");
  }

  return (
    <form onSubmit={enviar} className="ml-1 flex shrink-0 items-center gap-1">
      <Input
        type="number"
        min={0}
        step={1}
        inputMode="numeric"
        placeholder="Qtd"
        value={texto}
        onChange={(e) => setTexto(e.target.value)}
        aria-label={`Novo saldo de ${rotulo}`}
        className="h-8 w-20 px-2 text-right tabular-nums"
      />
      <Button
        type="submit"
        size="sm"
        disabled={valor === null}
        aria-label={`Definir saldo de ${rotulo}`}
      >
        OK
      </Button>
    </form>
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
          <Input
            id="mat-nome"
            required
            value={campos.nome}
            onChange={mudar("nome")}
            className="bg-card"
          />
        </div>
        <div className="grid gap-1.5">
          <Label htmlFor="mat-unidade">Unidade</Label>
          <Input
            id="mat-unidade"
            required
            value={campos.unidade}
            onChange={mudar("unidade")}
            className="bg-card"
          />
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
