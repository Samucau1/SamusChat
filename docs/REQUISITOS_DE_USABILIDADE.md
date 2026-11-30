# Usabilidade de mensagens, voz e servidores

| Recurso | Situação no código | Próxima entrega ou verificação |
| --- | --- | --- |
| Cargos de servidor | O backend aplica os cargos de administrador, moderador e membro. A web permite administrá-los. | Conferir a experiência de administração pelo APK. |
| Push to Talk | As chamadas têm controle de mudo. Segurar para falar está pendente. | Adicionar tecla configurável na web e botão de toque prolongado no APK. Soltar, perder foco ou sair deve fechar o microfone. |
| Cancelamento de eco | A web solicita cancelamento de eco ao capturar o microfone. O APK usa o módulo de áudio do WebRTC. | Verificar a eficácia entre alto-falante e microfone do Moto G7 em chamada real. |
| Fotos e vídeos | Nos canais, tocar na miniatura abre a mídia dentro da web ou do APK. O ícone superior direito permite salvar uma cópia. | Validar com fotos e vídeos reais no celular, inclusive vídeos antigos identificados como arquivo. |
| Câmera no servidor | A web transmite câmera no canal de voz. O APK tem câmera na ligação direta. | Levar o comando de câmera ao canal no APK e testar envio e recepção entre clientes. |
| Bot na chamada | O fluxo de convite de bot está pendente. | Definir a função do bot, quem pode convidá-lo e quais dados da chamada ele precisa acessar. |
| Servidor definitivo | O SamusChat grava a comunidade, os canais e os membros no banco. A disponibilidade contínua depende da hospedagem. | Confirmar o banco em uso e testar a restauração de servidores, mensagens e anexos em ambiente separado. |
| Editar mensagens | A interface oferece exclusão. A edição do texto enviado está pendente. | Permitir ao autor editar, indicar que houve edição e sincronizar a mudança na web e no APK. |

Para as próximas entregas de interface, priorizar edição de mensagens e Push to Talk. Em paralelo, verificar a persistência da hospedagem. Depois, completar a câmera de canal no Android e definir o comportamento do bot.
