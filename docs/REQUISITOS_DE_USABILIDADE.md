# Usabilidade de mensagens, voz e servidores

## Entrega web de 01/12/2026

Implementação local; não publicada na hospedagem. O Android permanece para a próxima etapa, prevista pelo usuário para 02/12.

| Recurso | Comportamento na web |
| --- | --- |
| Participantes nos canais | Apenas fotos ou ícones de pessoa, sem nomes visíveis. Clique abre o perfil sem entrar na chamada. Alvos de toque com 44 px, teclado e foco preservado. |
| Identidade visual | Avatares com cantos arredondados e borda em degradê seguindo o tema; Rosa Eclipse, Azul Meia-noite, Preto Absoluto e Ultravioleta disponíveis em Configurações → Aparência. |
| Indicadores de mídia | Ícones de microfone silenciado, câmera ligada e transmissão. Na lista, os textos aparecem ao passar o mouse ou focar; dentro da chamada, aparecem junto ao participante. |
| Quem está falando | Detecção local do áudio recebido e do microfone, com contorno no tema e indicação “Falando”. Microfone silenciado não ativa o destaque. |
| Presença em tempo real | Eventos STOMP após commit avisam entradas, saídas, expiração e mudanças de mídia. A web recarrega a lista autorizada e mantém consulta periódica, recuperação após reconectar e atualização ao voltar à aba. |
| Compatibilidade | Estados de mídia ausentes nos clientes antigos continuam desconhecidos. Os novos campos não mudam os contratos anteriores de entrada, saída e sinalização. |

### Contratos para a próxima etapa Android

- `GET /api/servers/{id}/voice-presence`: salas com `channelId` e `participants`; cada participante contém identidade pública no campo `email`, `username`, `avatarUrl`, `muted`, `cameraEnabled` e `sharing`. Estados podem ser `null` para clientes antigos. A consulta exige ser membro, não entra na chamada, não renova presença e não retorna SDP.
- `PUT /api/channels/{id}/call/media`: envia os três booleanos `muted`, `cameraEnabled` e `sharing`; só o próprio participante ativo pode atualizar seu estado. O heartbeat continua na consulta da chamada.
- Inscrição STOMP em `/topic/server/{id}/voice-presence`: recebe somente `{serverId}` e deve solicitar uma nova lista. Validar a associação ao servidor tanto na inscrição quanto na entrega. Após reconectar, inscrever novamente e buscar a lista completa.
- Migração aditiva `V13__voice_media_presence.sql`: os três campos são opcionais no banco. A web anuncia o estado por REST; participantes web também recebem mudanças de silêncio pelo canal WebRTC para o destaque responder imediatamente ao Push to Talk.

### Persistência e backup

O backup criptografado existente de 25/11 foi restaurado novamente em PostgreSQL 16 isolado e sem rede. A verificação dos hashes passou; os dados das 13 tabelas originais permaneceram iguais após o ensaio SQL de V10 a V13. O teste separado de Flyway em PostgreSQL também preservou contas, vínculos, mensagens e imagens ao migrar de V9 para V13. O script reutilizável é `scripts/Test-PostgresBackup.ps1`; relatórios privados ficam junto ao backup em `logs/private-backups`, fora do Git.

Em 01/12, foi gerado também um backup atualizado do PostgreSQL do Render, somente leitura e com TLS verify-full, criptografado com Windows DPAPI CurrentUser. A restauração em PostgreSQL 16.16 local separado recuperou as 15 tabelas; o ensaio SQL de V12 e V13 preservou os dados existentes. Os hashes foram conferidos e não foram encontrados anexos ou imagens referenciados sem conteúdo persistido no banco. A regra temporária de acesso externo foi removida, e as credenciais e os arquivos de teste foram apagados. Os arquivos privados permanecem fora do Git em `logs/private-backups/release-20261201`.

O build Docker da imagem `samuschat-web:20261201-candidate` também foi concluído com sucesso. Não houve deploy, reinício da hospedagem nem validação de chamadas em redes externas nesta entrega.

### Verificações executadas

- Build web: `npm run build` aprovado.
- Backend: 42 testes de presença, mídia, permissões, publicação após commit, Redis e persistência aprovados; mais 1 teste de migração real em PostgreSQL 16 aprovado.
- Navegador: 22 cenários aprovados nas suítes `api-contract`, `themes`, `voice-presence`, `voice-realtime`, `room-camera`, `media-playback`, `consolidated-server` e `room-soak`.
- A integração usa API local e contas descartáveis. Conferidos eventos WebSocket, reconexão, abertura de perfil, três participantes com câmera e tela simultâneas, entrada tardia, recuperação de mídia e Push to Talk. O teste sustentado mediu 30 segundos de crescimento dos bytes de voz, quadros de vídeo e blocos de áudio recebidos, e verificou a liberação da captura ao sair.
- As fontes de mídia são sintéticas; esses resultados não medem a qualidade de microfones reais nem comprovam TURN e conectividade nas redes dos usuários.

## Demais recursos e paridade Android

| Recurso | Situação no código | Próxima entrega ou verificação |
| --- | --- | --- |
| Cargos de servidor | O backend aplica os cargos de administrador, moderador e membro. A web permite administrá-los. | Conferir a experiência de administração pelo APK. |
| Push to Talk | A web permite escolher uma tecla ou combinação em Microfone para falar na ligação direta e no canal de voz enquanto a janela está em foco. | Adicionar botão de toque prolongado no APK. |
| Cancelamento de eco | A web solicita cancelamento de eco ao capturar o microfone. O APK usa o módulo de áudio do WebRTC. | Verificar a eficácia entre alto-falante e microfone do Moto G7 em chamada real. |
| Fotos e vídeos | Nos canais, tocar na miniatura abre a mídia dentro da web ou do APK. O ícone superior direito permite salvar uma cópia. | Validar com fotos e vídeos reais no celular, inclusive vídeos antigos identificados como arquivo. |
| Câmera no servidor | A web transmite câmera no canal de voz. O APK tem câmera na ligação direta. | Levar o comando de câmera ao canal no APK e testar envio e recepção entre clientes. |
| Bot na chamada | O fluxo de convite de bot está pendente. | Definir a função do bot, quem pode convidá-lo e quais dados da chamada ele precisa acessar. |
| Servidor definitivo | O SamusChat grava a comunidade, os canais e os membros no banco. A disponibilidade contínua depende da hospedagem. | Confirmar o banco em uso e testar a restauração de servidores, mensagens e anexos em ambiente separado. |
| Editar mensagens | A web permite ao autor editar o texto e indica que a mensagem foi editada. | Conferir a paridade e a sincronização com o APK. |

Na próxima etapa Android, levar os temas, os avatares com presença em tempo real, os estados de mídia, a câmera de canal e o Push to Talk por toque prolongado. Depois, conferir os fluxos entre web e APK em redes diferentes e a persistência da versão efetivamente hospedada. O bot permanece como uma decisão separada de produto.
