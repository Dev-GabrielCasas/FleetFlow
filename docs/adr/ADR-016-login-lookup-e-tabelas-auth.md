# ADR-016: Busca de login com SECURITY DEFINER e tabelas `auth_*` sem RLS
Status: aceita.

Problema: no login a conta ainda é desconhecida, mas `app_user` tem RLS por conta.

Decisão:
- Duas funções `SECURITY DEFINER` (`find_login_by_email`, `find_login_by_username`) devolvem no máximo uma linha, por chave exata. O papel da aplicação só recebe `EXECUTE` nelas, sem poder listar usuários.
- O dono do schema ganha uma política de leitura própria (`TO fleetflow_owner`), mantendo `FORCE ROW LEVEL SECURITY` em todas as tabelas.
- Tabelas de autenticação usam o prefixo `auth_`, não têm RLS e são acessadas só pelo módulo `identity` (e pelo limitador de tentativas). O teste de segurança do banco exige RLS forçado em qualquer outra tabela.
- Tokens guardados como hash SHA-256; senhas com Argon2id.
- Disambiguação do login: domínio com ponto = e-mail (admin/gestor); sem ponto = `usuario@slug` (operador). Slugs não aceitam ponto, e e-mails de admin/gestor precisam ter ponto no domínio.

Consequências: o RLS continua valendo para o código da aplicação; a exposição fica restrita a duas consultas por chave exata. Funções `SECURITY DEFINER` precisam de `search_path` fixo (feito) e revisão a cada mudança.
