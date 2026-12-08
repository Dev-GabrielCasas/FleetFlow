# ADR-019 — Verificação em duas etapas (TOTP) e recuperação de senha

**Status:** aceita (PR 3b). Cobre RF-03, RF-04, US-02 e US-03.

## MFA por TOTP
- **Padrão:** TOTP (RFC 6238, HMAC-SHA1, 6 dígitos, 30 s), que todo aplicativo autenticador entende. Implementado com o HMAC do JDK (poucas linhas, conferido nos testes com os vetores oficiais da RFC), sem biblioteca. Só o QR code usa uma biblioteca (zxing `core`).
- **Obrigatório** para ADMIN e MANAGER (`fleetflow.mfa.enforce-for-managers`, padrão `true`); opcional para OPERATOR. Quem exige e ainda não configurou só vê a tela de configuração (`MfaGateFilter`).
- **Segredo cifrado no banco** (AES-256-GCM, chave `MFA_ENCRYPTION_KEY` fora do banco, id do usuário como dado associado). Não dá para guardar só o hash, pois precisamos do segredo para conferir o código. Segredo "pendente" até a pessoa provar um código na configuração.
- **Sem reuso:** o último intervalo de 30 s aceito é gravado com um UPDATE condicional atômico (`mfa_last_step`). Janela de tolerância: ±1 intervalo.
- **Bloqueio (US-02):** 5 códigos errados seguidos bloqueiam por 15 min, até para o código certo. Por usuário, no `auth_rate_limit`.
- **Códigos de recuperação:** 10 códigos de 80 bits, uso único, só o hash (SHA-256) no banco, tabela `mfa_recovery_code` COM RLS (só é lida depois de saber a conta). Mostrados uma única vez, sem redirecionamento.
- **Sessão:** ao subir de nível (código aceito, MFA configurado) a sessão é regravada e o id é girado (`SessionUser.replace`).
- **Defesa em profundidade:** `AccessControl.requirePermission` também nega quem ainda deve MFA ou troca de senha.

## Recuperação de senha
- Link por e-mail, 30 min, uso único; pedir outro invalida o anterior. Resposta idêntica para e-mail existente ou não. Limites por IP e por e-mail.
- A política de senha é validada ANTES de consumir o link (senha fraca não o queima).
- Trocar a senha encerra todas as sessões do usuário e envia um aviso por e-mail. O MFA continua exigido no próximo login.
- Operadores não têm e-mail: o administrador redefine a senha deles (PR de gestão de usuários).

## Riscos e limites conhecidos
- Perder a `MFA_ENCRYPTION_KEY` invalida todos os MFAs (todos reconfiguram). Trocá-la exige recifrar os segredos; ainda não há rotação de chave.
- Sem rotação/regeneração de códigos de recuperação e sem "desativar MFA" por conta própria no MVP. Quem perde o celular e os códigos precisa que o administrador redefina o MFA (PR de gestão de usuários); se for o único administrador, só pelo desenvolvedor, direto no banco.
- Pequena diferença de tempo entre e-mail existente e inexistente no pedido de recuperação (o envio só acontece no primeiro caso).
- O bloqueio por login/IP permite travar a conta de outra pessoa por 15 min (ADR-018).
- Desligar `enforce-for-managers` em produção remove a exigência de MFA: só para desenvolvimento.
