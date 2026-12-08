# ADR-020 — Gestão de usuários pelo administrador

**Status:** aceita (PR 4). Cobre RF-07 e RF-20.

## Decisões
- **Quem cria quem:** a pessoa que cadastra a empresa é o ADMIN dela (ela é a dona/gestora). O ADMIN cria os OPERADORES na tela "Equipe". Operador não se cadastra sozinho e não recebe link: o sistema gera usuário + senha provisória (12 caracteres, sorteada com `SecureRandom`), mostrada **uma única vez**, sem redirecionamento (não vai para URL nem sessão). No primeiro acesso a troca é obrigatória.
- **Login do operador:** `usuario@codigo-da-empresa` (a tela mostra o login completo já montado para o ADMIN repassar).
- **Permissão no serviço:** todo método do `UserAdminService` começa em `requirePermission(USER_MANAGE)`. O `accountId` vem da sessão, nunca de parâmetro. Com o RLS, o id de um usuário de outra empresa vira "não encontrado" (não "sem permissão"), então nada vaza.
- **Desativar, não apagar:** o histórico (apontamentos, auditoria) precisa continuar apontando para a pessoa. Desativar derruba todas as sessões (`SessionRevoker`) e o login passa a falhar com a mesma mensagem genérica de senha errada.
- **Nova senha só para operador:** ADMIN/MANAGER usam "Esqueci minha senha" (link no e-mail do dono). Assim ninguém, além do dono do e-mail, define a senha de um administrador.
- **Redefinir MFA:** remove o segredo e os códigos de recuperação e encerra as sessões. Admin/gestor refazem a configuração no próximo login (obrigatória).
- **Autoproteção:** o ADMIN não desativa nem redefine o MFA da própria conta (evita trancar a empresa fora do sistema). Como só ADMIN gerencia e não pode se desativar, a empresa nunca fica sem administrador ativo.
- **Confirmação sem JavaScript:** ações destrutivas usam `<details>` + botão "Confirmar" (a CSP não permite script inline).

## Fora deste PR (de propósito)
- Criar GESTOR/outro ADMIN por convite por e-mail (precisa de novo tipo de token). Hoje só o primeiro ADMIN e os operadores.
- Editar o nome depois de criado; promover/rebaixar perfil.
- Papel de "desenvolvedor" da plataforma e `account.status`/fim do período de teste: ficam para um PR próprio, fora do escopo de uma empresa.

## Riscos conhecidos
- A senha provisória aparece na tela do ADMIN; se ele atualizar a página após criar, o navegador pede para reenviar o formulário e isso geraria erro de "usuário já existe" (inofensivo). Para nova senha, use "Gerar nova senha".
- Não há log de auditoria de quem desativou/redefiniu (entra com o módulo de auditoria).
