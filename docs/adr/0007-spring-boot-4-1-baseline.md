---
status: accepted
---

# Baseline: Java 25 e Spring Boot 4.1.x

A biblioteca é construída e testada com Java 25 e a linha estável 4.1.x do Spring Boot.

**Consequência:** no Spring Boot 4, a auto-configuração de cada tracer fica em módulos dedicados. O exemplo que integra com o Micrometer Tracing precisa declarar essas dependências explicitamente, e a documentação do starter precisa dizer isso.
