# AGENTS.md

<!-- Copiado do java-agent-starter. O setup das skills acrescenta abaixo um bloco "## Agent skills"; não apague esse bloco. -->

## Projeto

Prova de conceito de um Spring Boot Starter para gerenciamento automático de identificadores de correlação, extração declarativa de contexto de negócio, gerenciamento do ciclo de vida do MDC e propagação segura de contexto em sistemas distribuídos.

Antes de projetar ou implementar, leia:

- `docs/architecture.md`: componentes, fronteiras e decisões de arquitetura;
- `CODING_STANDARDS.md`: padrões de código e de testes, cobrados na revisão;
- `GLOSSARY.md` e `docs/adr/`, se existirem.

## Regras

1. **Não implemente sem spec e tickets aprovados por mim.** Aprovado = a spec tem, no topo, uma linha `Approved: <data>` escrita por mim. O label `ready-for-agent` sozinho não autoriza.
2. **Use a skill `tdd` para implementar.** Combine comigo os seams (onde os testes ficam) antes do primeiro teste. Prefira a interface pública do componente (`api`).
3. **Só o que foi pedido.** Nada de features extras, abstrações "para o futuro" ou mudanças fora do ticket. Se faltar informação, pare e pergunte.
4. **Sem autorização explícita, nada de:** commit, push, merge, PR, apagar arquivos ou descartar alterações. Não use `/implement` nem `/implement-spec`, porque elas fazem commit sozinhas.
5. **Nunca grave segredos** (tokens, senhas, chaves) em arquivos, logs ou mensagens.
6. **Conflito entre spec, ADR e código: pare e me mostre.** Não altere a spec para justificar o código.
7. **Não diga que rodou algo sem ter rodado.** Mostre o comando e o resultado dos testes.

## Testes

- Linux / macOS: `./gradlew check`
- Windows (PowerShell): `.\gradlew.bat check`

**Prova por mutação.** Um teste novo que passa de primeira, sem o vermelho do TDD, ainda não provou nada. Prove-o com uma mutação manual:

1. Altere de propósito o código de produção, quebrando o comportamento que o teste diz verificar.
2. Rode o teste. Ele precisa falhar; se continuar verde, reforce o teste.
3. Restaure o código original e rode de novo: tudo volta a passar.
4. Registre no comentário do ticket a mutação aplicada e os testes que falharam.

Specs e tickets ficam em `.scratch/` e são versionados. Não coloque `.scratch/` no `.gitignore`.

## Agent skills

### Issue tracker

Issues e specs ficam como markdown local em `.scratch/<feature>/`, versionados. Veja `docs/agents/issue-tracker.md`.

### Triage labels

Os cinco papéis canônicos com os nomes padrão (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`), registrados na linha `Status:` de cada issue. Veja `docs/agents/triage-labels.md`.

### Domain docs

Single-context: um `GLOSSARY.md` e um `docs/adr/` na raiz. Veja `docs/agents/domain.md`.
