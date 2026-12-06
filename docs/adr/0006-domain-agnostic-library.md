---
status: accepted
---

# Biblioteca agnóstica de domínio

A biblioteca não conhece chaves de domínio (`endToEndId`, `transactionId`, chave Pix…) nem traz padrões específicos de Pix. Ela oferece o mecanismo; o domínio vem da configuração e das annotations da aplicação. Os exemplos (`samples/payment-service`) mostram o uso com Pix.

**Por quê:** manter a biblioteca reutilizável fora de pagamentos, e evitar que regras de um domínio vazem para todos os usuários.
