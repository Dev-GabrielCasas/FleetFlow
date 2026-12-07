# ADR-017: Cadastro de empresa, confirmação de e-mail e proteção contra abuso
Status: aceita.

Decisões:
- **Atômico:** conta, unidade e administrador na mesma transação (`AccountService.register` com callback na mesma transação). Não existe conta sem administrador.
- **Resposta uniforme (US-01):** e-mail novo ou já cadastrado produzem a mesma resposta na tela. O dono do e-mail recebe a diferença por mensagem. O hash da senha é calculado nos dois casos para igualar o tempo de resposta.
- **Reenvio natural:** e-mail já cadastrado e ainda não confirmado recebe um link novo; o anterior é invalidado.
- **Confirmação em duas etapas:** o link do e-mail (GET) só mostra um botão; o POST consome o token. Pré-visualizadores de link e antivírus fazem GET sozinhos e não gastam o token.
- **Token:** 256 bits aleatórios, guardado só como hash SHA-256, uso único, validade de 24 horas.
- **Limites:** por IP e por hash do e-mail, 1 hora, no Postgres (`auth_rate_limit`). Impede automação em massa e uso do formulário para encher a caixa de terceiros.
- **E-mail:** interface `EmailSender`; SMTP em produção, Mailpit em desenvolvimento. O envio acontece depois do commit.
- **Segurança web:** CSRF ligado, CSP sem `unsafe-inline`, `Referrer-Policy: no-referrer`, lista de permissões (`denyAll` por padrão).
- **Slug da empresa** gerado do nome, com sufixo aleatório em caso de colisão; o usuário o vê após confirmar o e-mail.

Limitações conhecidas (a tratar depois):
- Atrás de proxy reverso, o IP do cliente depende de configurar `X-Forwarded-For` com confiança apenas no proxy (Fase 7). Sem isso, o limite por IP enxerga o IP do proxy.
- O tempo de resposta ainda pode diferir levemente entre os dois caminhos (envio de e-mail síncrono).
- Textos legais são rascunho e exigem revisão profissional antes de clientes externos.
