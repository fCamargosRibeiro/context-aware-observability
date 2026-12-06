# Issue tracker: Markdown local

Issues e specs deste repo ficam como arquivos markdown em `.scratch/`, versionados no Git. Não coloque `.scratch/` no `.gitignore`.

## Convenções

- Uma feature por diretório: `.scratch/<feature-slug>/`
- A spec é `.scratch/<feature-slug>/spec.md`
- Tickets de implementação são um arquivo por ticket em `.scratch/<feature-slug>/issues/<NN>-<slug>.md`, numerados a partir de `01`; nunca um único arquivo com todos os tickets
- O estado de triagem fica numa linha `Status:` perto do topo de cada issue (os valores estão em `triage-labels.md`)
- Comentários e histórico de conversa são acrescentados ao fim do arquivo, sob o cabeçalho `## Comments`

## Quando uma skill disser "publish to the issue tracker"

Crie um novo arquivo em `.scratch/<feature-slug>/`, criando o diretório se necessário. Nada é publicado fora do repositório.

## Quando uma skill disser "fetch the relevant ticket"

Leia o arquivo no caminho referenciado. Normalmente o usuário informa o caminho ou o número da issue.

## Operações de wayfinding

Usadas por `/wayfinder`. O **map** é um arquivo, com um arquivo **child** por ticket.

- **Map**: `.scratch/<effort>/map.md` (corpo com Notes / Decisions-so-far / Fog).
- **Child ticket**: `.scratch/<effort>/issues/NN-<slug>.md`, numerado a partir de `01`, com a pergunta no corpo. Uma linha `Type:` registra o tipo (`research`/`prototype`/`grilling`/`task`); uma linha `Status:` registra `claimed`/`resolved`.
- **Blocking**: uma linha `Blocked by: NN, NN` perto do topo. O ticket está desbloqueado quando todos os arquivos listados estão `resolved`.
- **Frontier**: varrer `.scratch/<effort>/issues/` por arquivos abertos, desbloqueados e não reivindicados; vence o de menor número.
- **Claim**: definir `Status: claimed` e salvar antes de qualquer trabalho.
- **Resolve**: acrescentar a resposta sob o cabeçalho `## Answer`, definir `Status: resolved` e então acrescentar um ponteiro de contexto (resumo + link) em Decisions-so-far no `map.md`.
