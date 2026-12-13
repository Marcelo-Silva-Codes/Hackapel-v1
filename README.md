# S.U.P.R.I. – Sistema Unificado de Previsão, Resguardo e Insumos

Defesa Civil de Pelotas · HackaPel 2026 ("Pelotas Resiliente")

Quando chega um alerta de enchente, o sistema prevê quantas casas e pessoas serão atingidas e **quanto de cada material a Defesa Civil precisa ter, quanto já tem e quanto falta comprar**.

Explicação completa (para a banca e para a equipe): **[docs/sistema.md](docs/sistema.md)**.

## Três pedaços

| Pasta | O que é | Porta |
|---|---|---|
| `/` (raiz) | Back de previsão (Java 21, Spring Boot 3.5): nível da água, XGBoost treinado e listas de compra | 8080 |
| `estoque-api/` | Back de estoque (Spring Boot 4.2 + PostgreSQL): estoque, avisos de compra e nota fiscal (Groq) | 8081 |
| `front/` | Tela (TanStack/React) | 5173 |

## Como rodar

Pré-requisitos: JDK 21 ou mais novo, Node 20 ou mais novo, PostgreSQL com o banco `hackapel_db`.

```powershell
# 1. Chave da IA (nota fiscal): copie .env.example para .env e preencha. O .env NUNCA vai para o git.

# 2. Previsão (porta 8080)
.\mvnw.cmd spring-boot:run

# 3. Estoque (porta 8081). Com senha no PostgreSQL: $env:ESTOQUE_DB_PASSWORD="..."
cd estoque-api; .\mvnw.cmd spring-boot:run

# 4. Tela (porta 5173). Na primeira vez: npm install
cd front; npm run dev
```

Abrir http://localhost:5173. Estoque simulado para a demonstração: `python scripts/popular_estoque_demo.py`.

## Testes

- Previsão: `.\mvnw.cmd test` (com o servidor da 8080 desligado)
- Estoque: `cd estoque-api; .\mvnw.cmd test`
- Tela: `cd front; npx vitest run`

## Dados

Os dados brutos (Atlas, CNEFE, LicitaCon, INMET) são grandes e ficam fora do git; os CSVs gerados em `dados/gerados/` são versionados. Como regerar: tabela de scripts em [CLAUDE.md](CLAUDE.md). Limitações e pendências: [docs/pendencias.md](docs/pendencias.md).

Só software livre (regra do edital, item 7.4).
