# Documentação do SamusChat

## Gestão, cargos e moderação — 11/12/2026

Na Web, abra a engrenagem do servidor e **Gerenciar servidor**. No Android, use **Gerenciar servidor** abaixo do cabeçalho. Cada área aparece conforme as permissões da conta; o backend também valida cada operação.

| Área | Uso |
| --- | --- |
| Servidor | Editar nome e descrição, escolher um canal público de boas-vindas e ativar a proteção contra spam |
| Canais | Renomear, ordenar pela posição, arquivar/restaurar, configurar privacidade por cargo e modo lento de 0 a 300 segundos |
| Cargos | Criar/editar nome, cor, hierarquia e permissões; atribuir um cargo personalizado por membro; excluir cargos sem vínculos |
| Moderação | Expulsar, banir/desbanir e silenciar/remover silenciamento, com motivo e confirmação |
| Histórico | Consultar as últimas 100 ações administrativas, com autor, destino e data |

O canal de boas-vindas precisa ser de texto, público e ativo. A Web o seleciona ao abrir o servidor. Arquivar preserva mensagens e anexos, bloqueia novos envios e impede entrada em chamadas. O canal continua disponível para consultar o histórico, respeitando suas permissões de acesso.

Canais privados aparecem e entregam conteúdo somente aos cargos autorizados, ao dono e a administradores. Essa regra vale para listagem, histórico, anexos, assinaturas WebSocket existentes e chamadas. Alterar o acesso de um canal encerra as conexões de voz daquele canal para renovar as permissões. Bots desta primeira API não acessam canais privados e não enviam em canais arquivados.

Os cargos base ADMIN, MOD e USER foram mantidos para os clientes existentes. Um cargo personalizado substitui as permissões padrão do membro; administradores e o dono mantêm todas as permissões. A hierarquia dos cargos personalizados vai de 1 a 99, abaixo de moderadores e administradores. Não é permitido gerenciar a si mesmo, o dono, um cargo igual/superior ou conceder permissões que o próprio ator não tenha. Só o dono concede o cargo base ADMIN. O dono não pode ser removido ou sair; transferência de propriedade ainda não foi implementada.

As permissões disponíveis são leitura, envio de mensagens, entrada em chamadas, câmera/transmissão, convites, gerenciamento de canais, cargos, servidor e bots, moderação e consulta ao histórico. Contas com convites/bots/canais delegados recebem as ações correspondentes na interface, sem precisar de ADMIN.

O silenciamento vai de 1 minuto a 28 dias e afeta mensagens, edições, anexos e chamadas no servidor escolhido. Não bloqueia a conta em outros servidores nem mensagens privadas. Banir remove a participação e bloqueia reentrada por link, código e rota numérica antiga. Desbanir permite uma nova entrada, sem restaurar automaticamente a participação ou o cargo antigo. Nenhuma dessas ações exclui o histórico de mensagens.

Com antispam ativado, membros comuns podem enviar até cinco mensagens a cada dez segundos por servidor. O modo lento é aplicado por canal. As verificações são coordenadas no banco para impedir envios paralelos que ultrapassem os limites; administradores/moderadores ficam isentos. Bots mantêm sua cota própria de API.

A permissão de câmera/transmissão é conferida antes de ativar a mídia nos clientes e no endpoint de estado da chamada. As salas continuam WebRTC entre participantes: o backend controla acesso e sinalização, mas não filtra os pacotes de mídia de um cliente modificado. Controle central do transporte exigiria um servidor de mídia.

As mudanças de esquema estão somente na nova migração **V16**, preservando as migrações anteriores e os dados existentes. A publicação e a distribuição para usuários permanecem pendentes; os testes USB usam **SamusChat Teste** (`com.samuschat.validation`) com contas e banco descartáveis, preservando o aplicativo principal.

### Validação das etapas 2, 3 e 4

| Verificação | Resultado |
| --- | --- |
| Backend, regressão completa com PostgreSQL habilitado | 205 testes: 203 aprovados, 2 de Redis ignorados, zero falhas/erros; `verify` aprovado |
| Casos adicionais de gestão e revogação de acesso | Suíte ampliada de 12 testes aprovada, incluindo assinatura WebSocket já aberta, anexo que passa a ser privado e áudio sem permissão de vídeo |
| Atualização PostgreSQL até V16 | Aprovada em bancos descartáveis, com preservação dos dados anteriores |
| Android, unidade/lint/build da variante de validação | 88 testes aprovados; lint com 0 erros e 24 avisos; APK gerado e instalado como SamusChat Teste |
| Web, build e regressão direcionada | TypeScript/Vite aprovados; 18 cenários aprovados de gestão, convites, bots, contratos REST e mensagens/anexos entre duas contas |
| Moto G7 Play, Android 10, USB | Aceite completo aprovado em 2 minutos: edição do servidor, renomeação de canal, criação de cargo, silenciamento com confirmação, envio bloqueado e histórico |

As capturas do aparelho foram conferidas em `logs/server-management-usb/`; as capturas Web estão em `logs/server-management-channels.png` e `logs/server-management-mobile.png`. O aplicativo principal não foi atualizado nem teve seus dados apagados. Os testes usaram uma API H2 local e contas descartáveis. Houve ajustes no roteiro USB para lidar com transições de acessibilidade, seleção do botão de confirmação e navegação horizontal das abas; a execução final completa passou.

Uma execução exploratória da suíte antiga `desktop.spec.ts` encontrou expectativas anteriores à central de amigos (por exemplo, a antiga tela inicial “Bem-vindo”). Ela não compõe o aceite desta entrega e precisa de atualização própria. O relatório JaCoCo também manteve o aviso de dados acumulados de `RedisConfig`; esta entrega não atribui uma nova porcentagem de cobertura à execução.

## Convites por link e bots Python — implementação local de 10/12/2026

Na Web, abra a engrenagem do servidor. No Android, use as ações abaixo do cabeçalho do servidor. As ações de **Convidar amigos** e **Bots e integrações** exigem cargo ADMIN.

### Convidar pessoas

1. Em **Convidar amigos**, escolha validade (1 hora, 24 horas ou 7 dias) e limite de entradas (1 a 100), e crie o link.
2. Copie o link ou envie para um amigo aceito pela lista. No Android também existe **Compartilhar**, que abre o seletor de aplicativos do aparelho.
3. Quem recebe pode abrir o link no navegador. Sem sessão, o convite permanece na URL durante login/cadastro. A entrada só acontece após a confirmação na prévia do servidor. Na Web e no Android, mensagens contendo links deste mesmo ambiente oferecem **Ver convite para servidor**. Também é possível colar o link na tela de entrada em servidores.
4. Após aceitar, a Web abre o primeiro canal de texto. No Android, aceitar pela busca seleciona o servidor; aceitar numa conversa adiciona o servidor à lista, atualizada ao abrir a área de servidores.
5. Use **Revogar convite** para impedir novas entradas. O limite é de 20 links ativos por servidor; links antigos não podem ser recuperados, pois somente o hash do segredo é persistido. O link completo é mostrado na criação.

Os códigos antigos de três caracteres e a rota de entrada por ID dos clientes instalados continuam funcionando. Revogar um link novo afeta somente aquele link: não fecha as outras formas de entrada. Membros podem encaminhar links que receberam; nesta primeira versão, criar e gerenciar links é uma ação de administrador. Links externos abrem a versão Web; não foi configurado Android App Links para um domínio específico.

### Criar e instalar um bot

1. Em **Bots e integrações**, informe nome e autorize as permissões necessárias. **Ler mensagens e histórico** vem desmarcada; ative leitura e envio para testar o exemplo `!ping`.
2. Crie o bot, copie seu token uma única vez e guarde em uma variável de ambiente. O token não é a senha da sua conta nem um JWT de usuário. A listagem nunca devolve o segredo.
3. O bot já fica instalado no servidor escolhido. Para outro servidor, compartilhe somente o ID do bot. Um ADMIN desse servidor usa **Instalar bot existente**, confere as permissões e autoriza a instalação. Ele não precisa receber o token.
4. O criador pode gerar outro token ou revogar o atual. Isso vale para todas as instalações daquele bot. Qualquer ADMIN do servidor pode editar suas permissões ou remover a instalação local. Há limite de 10 bots instalados por servidor.

O programa Python roda no computador/hospedagem do criador. Exemplo sem dependências externas, para Python 3.10 ou superior:

```powershell
cd examples/python-bot
$env:SAMUSCHAT_URL = 'https://ENDERECO-DO-SEU-SAMUSCHAT'
$env:SAMUSCHAT_BOT_TOKEN = 'TOKEN-COPIADO-DO-APLICATIVO'
# Execute primeiro sem esta variável para consultar os IDs impressos dos canais.
$env:SAMUSCHAT_CHANNEL_ID = 'ID-DO-CANAL-DE-TEXTO'
python ping_bot.py
```

O exemplo imprime os canais autorizados antes de validar o ID escolhido. Após **Bot ready**, envie `!ping` ou `!ajuda` no canal. Ctrl+C encerra. Na primeira execução, o cliente ignora o histórico anterior; nas próximas, retoma pelo arquivo local de cursor. Use um arquivo de cursor diferente por bot, ambiente e canal (`SAMUSCHAT_CURSOR_FILE`). A entrega usa cursor com possibilidade de repetição após interrupção entre responder e salvar; automações com efeitos externos precisam tratar duplicação.

Esta primeira API usa consulta HTTP periódica com cursor, páginas de até 100 mensagens, 120 leituras e 30 envios por minuto por bot em cada instância da API. O exemplo consulta um canal a cada cinco segundos, respeita `Retry-After` e ignora mensagens de bots para evitar ciclos. Não implementa Gateway WebSocket de bots, comandos slash registrados, eventos de entrada de membros, voz, acesso a mensagens privadas, execução de Python na plataforma ou compatibilidade com `discord.py`. A autenticação usa `Authorization: Bot scb_...`; as rotas são:

- `GET /api/bot-api/channels`
- `GET /api/bot-api/channels/{id}/messages?afterId=0`
- `POST /api/bot-api/channels/{id}/messages`, JSON `{"content":"Olá!"}`

Os novos recursos dependem das migrações **V14** (convites) e **V15** (bots e identificação de mensagens). Foram acrescentadas às migrações existentes, sem editar as versões anteriores. Antes de publicar, ensaiar a atualização com backup restaurável; esta implementação local não aplica migrações ao banco hospedado. Gerar e distribuir uma nova versão dos clientes para disponibilizar as telas novas.

Código do cliente Python: [samuschat_bot.py](../examples/python-bot/samuschat_bot.py). Exemplo executável: [ping_bot.py](../examples/python-bot/ping_bot.py).

### Validação desta implementação

| Verificação | Resultado |
| --- | --- |
| Backend, `mvnw verify`, com testes PostgreSQL habilitados | 196 testes: 194 aprovados, 2 ignorados, zero falhas/erros; build aprovado |
| Migrações PostgreSQL 16 em bancos descartáveis | Atualização até V15 e preservação de dados aprovadas |
| Android, unidade/lint/build debug | 86 testes aprovados; lint com 0 erros e 24 avisos; APK debug gerado |
| Web, TypeScript/Vite | Build aprovado |
| Edge, cenários focados de configurações, convites e bots | 10 cenários distintos aprovados; incluem login antes do convite, envio ao amigo escolhido, prévia, erro de link, identificação de bot e layout móvel |
| Exemplo Python contra API H2 local | Entrada por convite, resposta a `!ping` e parada após revogar o token aprovadas |

Os dois testes backend ignorados exigem integração Redis. Os cenários Web novos simulam a API; o teste Python exercita uma API real com dados descartáveis. As capturas Web foram inspecionadas em desktop e largura móvel. As novas telas Android ainda precisam de aceite em aparelho físico. Não houve publicação, instalação no celular ou alteração no banco hospedado. O relatório JaCoCo emitiu aviso de dados acumulados incompatíveis para `RedisConfig`; não se atribui uma nova medição de cobertura a esta execução.

## Outros guias

- [Migração do PostgreSQL: preparação 1.5.0, Neon/Supabase e ensaio — atualizado em 01/12/2026](PLANO_MIGRACAO_POSTGRES_GRATUITA_2026-11-24.md)

- [Beta gratuita no Render: configuração e limites](DEPLOY_RENDER.md)

- [Reconexão progressiva e recuperação sem consultas sobrepostas — 04/11/2026](RECONEXAO_PROGRESSIVA_2026-11-04.md)

- [Relatório de estabilidade, alta demanda e estratégia de evolução — 31/10/2026](RELATORIO_ESTABILIDADE_ESCALABILIDADE_2026-10-31.md)

- [Investigação de voz, áudio de transmissão e tela cheia — 16/10/2026](CORRECOES_MIDIA_2026-10-16.md)

- [Launcher PC: iniciar serviços e abrir o navegador](LAUNCHER_PC.md)

- [Privacidade e limpeza das contas locais — 16/10/2026](PRIVACIDADE_CONTAS_2026-10-16.md)

- [Mensagens privadas por WebSocket: implementação e regressão — 16/10/2026](REGRESSAO_WEBSOCKET_PRIVADO_2026-10-16.md)

- [Navegação por gestos e remoção do X no Android — 16/10/2026](NAVEGACAO_GESTOS_ANDROID_2026-10-16.md)

- [Relatório de desenvolvimento e validação — 14/10/2026](RELATORIO_DESENVOLVIMENTO_2026-10-14.md)
- [Relatório Word com imagens — 14/10/2026](SamusChat_Relatorio_2026-10-14.docx)
- [Regressão antes da publicação — 14/10/2026](REGRESSAO_PUBLICACAO_2026-10-14.md)
- [Sessão persistente no Android](SESSAO_ANDROID.md)
- [Áudio entre PC e celular — 14/10/2026](REGRESSAO_AUDIO_PC_CELULAR_2026-10-14.md)
- [Diagnóstico das mensagens privadas — 14/10/2026](REGRESSAO_MENSAGENS_PC_CELULAR_2026-10-14.md)
- [Tela cheia e rotação das transmissões](TELA_CHEIA_ROTACAO_PC_ANDROID.md)

- [MVP desktop integrado à mesma API do Android](DESKTOP_API.md)
- [Aceite desktop e regressao API/Postman — 09/10/2026](REGRESSAO_ACEITE_DESKTOP_2026-10-09.md)

- [Plano da beta externa — 12 a 16/10/2026](PLANO_BETA_2026-10-12.md)
- [APK e aceite manual no celular — 09/10/2026](REGRESSAO_APK_CELULAR_2026-10-09.md)
- [Instalacao do APK e configuracao Google](INSTALACAO_CELULAR.md)

- [Relatório de hoje com imagens (Word) — 08/10/2026](SamusChat_Relatorio_2026-10-08.docx)
- [Regressão antes do commit e push — 08/10/2026](REGRESSAO_PUBLICACAO_2026-10-08.md)

- [Regressao de midia e estabilidade aprovada em emuladores — 08/10/2026](REGRESSAO_MIDIA_ESTABILIDADE_2026-10-08.md)

- [Validacao de chamadas, transmissao e estabilidade](VALIDACAO_CHAMADAS_TRANSMISSAO_ESTABILIDADE.md)
- [Estudo de hospedagem, celulares reais e atualizacoes](ESTUDO_HOSPEDAGEM_CELULARES_ATUALIZACOES.md)

- [Regressao da paleta e launcher — 07/10/2026](REGRESSAO_PALETA_LAUNCHER_2026-10-07.md)

- [Regressao da interface de chamadas, API e Postman — 07/10/2026](REGRESSAO_INTERFACE_CHAMADAS_2026-10-07.md)
- [Colecao Postman: metodos HTTP e ciclo de chamadas](postman/README.md)

- [Regressão de anexos e teclado antes do push](REGRESSAO_ANEXOS_TECLADO.md)

- [Envio de anexos nos canais de texto do Android](ANEXOS_ANDROID.md)

- [Regressão da API, Android e desktop — 06/10/2026](REGRESSAO_API_DESKTOP_ANDROID.md)

- [Prévia da tela compartilhada no Android](PREVIA_COMPARTILHAMENTO.md)

- [Desktop: plano, tecnologias, entradas e protótipo MVC](DESKTOP_MVC.md)
- [Inicialização automática: Docker, API e celular USB](INICIALIZACAO_AUTOMATICA.md)

- [Chamadas individuais, compartilhamento de tela e áudio interno](CHAMADAS_INDIVIDUAIS.md)
- [Regressão de chamadas e capturas da versão atual](REGRESSAO_CHAMADAS.md)
- [Perfis, permissões e canais de chamada em grupo](CANAIS_DE_CHAMADA.md)
- [Regressão da etapa de perfis e canais de chamada](REGRESSAO_CANAIS_DE_CHAMADA.md)

- [Guia do projeto: instalação, execução e arquitetura](GUIA_PROJETO.md)
- [Android: interface, contratos e testes](ANDROID.md)
- [Regressão da navegação e stress de toques](REGRESSAO_NAVEGACAO.md)
- [Documentação consolidada v3](DOCUMENTACAO_V3.md)
- [Etapa 10: regressão da API](ETAPA_10.md)
- [Etapa 13: CI/CD e escalabilidade](ETAPA_13.md)
- [Etapa 14: interface e portfólio](ETAPA_14.md)
- [Visão original do projeto](VISAO_ORIGINAL.md)
- [Documento histórico v2.1 (Word)](SamusChat_Documentacao_v2_1.docx)

- [Fotos compartilhadas e atividade de voz](AVATARES_E_ATIVIDADE_DE_VOZ_2026-10-16.md)
- [Enquadramento de foto e áudio Opus da transmissão](RECORTE_E_AUDIO_OPUS_2026-10-16.md)
- [Desempenho e orçamento da captura Android](DESEMPENHO_ANDROID_2026-10-20.md)
- [Investigação dos cortes de áudio, vídeo e negociação SDP](ESTABILIDADE_MIDIA_2026-10-20.md)

Os comandos dos guias usam a raiz do repositório como referência, exceto quando indicam uma pasta específica. Capturas ficam em `images/`; logs e relatórios gerados permanecem nas pastas de build, fora do Git.
# Beta local de 20/10/2026

[Mensagens em tempo real, nao lidas, notificacoes e validacao da beta local](BETA_LOCAL_2026-10-20.md).
