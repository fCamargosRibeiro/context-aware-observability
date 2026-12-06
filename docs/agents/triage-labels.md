# Triage labels

As skills falam em cinco papéis canônicos de triagem. Este arquivo mapeia esses papéis para os valores usados neste repo. Como o tracker é markdown local, o valor vai na linha `Status:` de cada arquivo de issue.

| Label em mattpocock/skills | Label neste repo   | Significado                                   |
| -------------------------- | ------------------ | --------------------------------------------- |
| `needs-triage`             | `needs-triage`     | O mantenedor precisa avaliar a issue          |
| `needs-info`               | `needs-info`       | Aguardando mais informações de quem reportou  |
| `ready-for-agent`          | `ready-for-agent`  | Totalmente especificada, pronta para um agente |
| `ready-for-human`          | `ready-for-human`  | Exige implementação humana                    |
| `wontfix`                  | `wontfix`          | Não será feita                                |

Quando uma skill citar um papel (por exemplo, "apply the AFK-ready triage label"), use o valor correspondente desta tabela.

`ready-for-agent` sozinho não autoriza implementação: a spec precisa ter, no topo, a linha `Approved: <data>` escrita pelo mantenedor (regra 1 do `AGENTS.md`).

Edite a coluna "Label neste repo" se o vocabulário mudar.
