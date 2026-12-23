# Espaços e Workplace — versão 1.6.3

A navegação web e Android usa as abas discretas aprovadas: ícones com rótulos, seleção suave com a cor do tema e um controle para recolher/mostrar o grupo. Recolher preserva a conversa aberta; a preferência é salva por conta em cada navegador ou aparelho. No Android, o perfil continua acessível mesmo com os espaços recolhidos.

Os rótulos são Pessoal, Comunidades e Workplace. Workplace aparece somente quando a lista autorizada de servidores da conta inclui uma equipe `WORK`. O dono e os membros da equipe podem vê-lo. A permissão de criar pilotos e o Premium pessoal não tornam o botão visível por si só. A conta pessoal continua a mesma; esta versão não cria outro login nem altera as permissões do servidor.

No Android, contas sem equipe têm somente as páginas Comunidades, Pessoal e Perfil. As páginas são identificadas por suas rotas, não por uma posição fixa: Perfil não vira Workplace quando uma equipe é adicionada. Convites e notificações atualizam a lista antes de navegar para uma equipe nova.

A mudança de rótulo não renomeia tabelas, IDs de equipes, históricos ou o tipo interno `WORK`. Não há migração de banco nesta versão; o esquema permanece em 17. A equipe de teste mantém dez licenças.

O atualizador introduzido na 1.6.2 anuncia o novo APK pelo catálogo existente, verificando versão, arquivo e assinatura. Quem ainda tem versão anterior à 1.6.2 precisa instalar uma versão com o atualizador uma vez, por cima, sem desinstalar.

O smoke test da pilha Docker passou a baixar o anexo pela API de cada backend através do proxy confiável. O teste continua conferindo autenticação, conteúdo, TLS e logout; não exige uma cópia em disco porque o armazenamento de anexos é PostgreSQL.
