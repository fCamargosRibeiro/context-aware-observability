# Domain docs

Como as skills de engenharia devem consumir a documentação de domínio deste repo ao explorar o código.

## Antes de explorar, leia

- **`GLOSSARY.md`** na raiz do repo.
- **`docs/adr/`**: leia os ADRs que tocam a área em que você vai trabalhar.

Se algum desses arquivos não existir, **siga em silêncio**. Não aponte a ausência nem sugira criá-los antecipadamente. A skill `/domain-modeling` (acionada via `/grill-with-docs` e `/improve-codebase-architecture`) os cria sob demanda, quando termos ou decisões forem de fato resolvidos.

## Estrutura

Repo single-context:

```
/
├── GLOSSARY.md
├── docs/adr/
│   ├── 0001-<decisao>.md
│   └── 0002-<decisao>.md
└── src/
```

## Use o vocabulário do glossário

Quando sua saída nomear um conceito de domínio (título de issue, proposta de refatoração, hipótese, nome de teste), use o termo como definido em `GLOSSARY.md`. Não troque por sinônimos que o glossário evita explicitamente.

Se o conceito ainda não estiver no glossário, isso é um sinal: ou você está inventando linguagem que o projeto não usa (reconsidere), ou há uma lacuna real (anote para `/domain-modeling`).

## Sinalize conflitos com ADRs

Se sua saída contradisser um ADR existente, não o sobrescreva em silêncio: pare e mostre o conflito ao mantenedor (regra 6 do `AGENTS.md`), por exemplo:

> _Contradiz o ADR-0003 (<título>), mas vale reabrir porque…_
