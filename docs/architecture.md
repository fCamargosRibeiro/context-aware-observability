# Arquitetura — <nome do projeto>

> Modelo C4 (Simon Brown) **deste** projeto. Mantenha curto e atualizado: o agente lê este arquivo antes de projetar ou implementar.
> Decisões difíceis de reverter vão para `docs/adr/` (a `grill-with-docs` cria quando necessário).

## 1. Drivers

O que molda a arquitetura. Preencha na primeira conversa com `/grill-with-docs`.

| Tipo | Item | Como saber se foi atendido |
|---|---|---|
| Qualidade | <ex.: isolamento entre requisições> | <ex.: 200 requisições concorrentes, 0 vazamentos de contexto> |
| Restrição | <ex.: Java 25, Spring Boot, sem dependência de tracing obrigatória> | — |

Escreva atributos de qualidade como algo **medível**. "Deve ser rápido" ou "thread-safe" não servem.

## 2. Contexto (C4 nível 1)

Quem usa o sistema e com quais sistemas externos ele conversa.

```mermaid
flowchart LR
    user["Pessoa: <quem usa>"] -->|"<faz o quê>"| sys["<Este sistema>"]
    sys -->|"<chama, via HTTPS>"| ext["Sistema externo: <nome>"]
```

## 3. Containers (C4 nível 2)

Unidades que executam ou guardam dados: aplicação, banco, fila. Um módulo Gradle **não** é um container.

| Container | Tecnologia | Responsabilidade |
|---|---|---|
| <ex.: API> | Spring Boot | |

## 4. Componentes (C4 nível 3)

**Cada linha é um pacote Java.** O nome aqui é o nome do pacote (`CODING_STANDARDS.md` §2).

| Componente (pacote) | Responsabilidade | Interface pública (`api`) | Usa |
|---|---|---|---|
| `<component>` | | `<Feature>Component` | — |

Regras:

- Componente novo ou fronteira alterada → atualizar esta tabela no mesmo ticket.
- A revisão compara esta tabela com os pacotes reais. Se divergirem, é um achado.

## 5. Fluxos importantes (C4 dinâmico)

Opcional. Descreva só os fluxos críticos, na ordem em que acontecem.

1. <passo 1>
2. <passo 2>

## 6. Riscos

Antes de uma feature arriscada, liste os riscos de forma independente (você e o agente, cada um por conta própria) e depois junte.

| Risco | Probabilidade | Impacto | O que fazer |
|---|---|---|---|

## 7. Decisões

| ADR | Decisão |
|---|---|
