# ADR-018 — Login, sessão e permissões

**Status:** aceita (PR 3a). Fecha a ADR-010.

## Decisão
- **Login:** Spring Security com formulário. Um único campo "e-mail ou usuário": domínio com ponto = e-mail (admin/gestor); sem ponto = `usuario@codigo` (operador, ADR-008). A conferência fica num `AuthenticationProvider` próprio, porque a busca precisa usar as funções SECURITY DEFINER (ADR-016), contar tentativas e igualar o tempo de resposta.
- **Sessão:** Spring Session JDBC (tabelas `spring_session*`, migration V4), cookie `SESSION` HttpOnly + SameSite=Lax (+ Secure em produção), expira em 8 h. O `principal_name` é o id do usuário, o que permite encerrar todas as sessões dele (`SessionRevoker`) ao desativar ou trocar a senha. Escolhemos o Postgres (e não cookie assinado ou memória) justamente para ter essa revogação imediata sem Redis.
- **Erros genéricos:** login inexistente, senha errada e conta desativada dão a mesma mensagem. Login inexistente confere a senha contra um hash falso para gastar o mesmo tempo. Só quem acerta a senha ouve "confirme seu e-mail".
- **Bloqueio:** 5 falhas por login e 20 por IP em 15 min (`fleetflow.login.*`). Enquanto bloqueado, nem a senha certa entra. O contador é pelo texto digitado, existindo ou não.
- **Operador:** senha provisória obriga a troca no primeiro acesso (filtro redireciona tudo para `/conta/senha`). Trocar a senha encerra todas as sessões.
- **Permissões:** matriz perfil × permissão em código (`Permissions`), checada nos serviços com `AccessControl.requirePermission` (o `accountId` vem da sessão, nunca da requisição). `PermissionsMatrixTest` espelha a matriz e falha se ela mudar sem revisão. Rotas: públicas listadas, `/app/**` e `/conta/**` exigem login, o resto é negado.
- `spring_session*` entra na exceção do teste-guardião de RLS, como `auth_*`.

## Consequências / riscos aceitos
- Bloquear por login permite a um atacante travar a conta de outra pessoa por 15 min (negação de serviço dirigida). Aceito no MVP; o usuário legítimo pode recuperar a senha (PR 3b).
- O IP vem de `getRemoteAddress()`. Atrás de proxy reverso será o IP do proxy: tratar `X-Forwarded-For` de proxy confiável na fase de deploy.
- Mudar as classes serializadas na sessão invalida sessões abertas (basta entrar de novo).
- A matriz de permissões é provisória: confirmar com os requisitos conforme as telas de cada módulo surgirem.
- MFA (obrigatório para admin/gestor, RF-03) e recuperação de senha por e-mail vêm no PR 3b. Até lá admin/gestor entram só com senha.
