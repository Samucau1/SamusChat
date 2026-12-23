# Atualizações do Android por APK

A versão 1.6.2-beta (código 19) introduz o atualizador. Quem usa 1.6.1 ou anterior precisa instalar esse APK uma vez, por cima da instalação existente, sem desinstalar. Não é possível adicionar o atualizador remotamente a um aplicativo nativo já instalado.

O aplicativo verifica o catálogo público ao abrir/retomar, com intervalo de seis horas entre verificações bem-sucedidas e cinco minutos entre tentativas automáticas com erro. O perfil oferece verificação manual e permite desligar a verificação automática. Uma atualização descoberta continua disponível depois de reiniciar o app, inclusive sem conexão.

Quando há uma versão maior compatível com o Android do aparelho, aparece um aviso. O download começa somente após o toque do usuário. O aplicativo verifica tamanho, SHA-256, nome do pacote, código/nome da versão e a mesma assinatura da instalação atual. Somente então oferece Instalar. O Android pode pedir autorização para o SamusChat instalar APKs e sempre controla a confirmação da instalação. O usuário pode adiar a atualização e continuar conversando.

O catálogo é `releases/android/latest.json`, na branch `deploy/render-free-beta` deste repositório. Os APKs vêm exclusivamente dos assets da release correspondente em `Samucau1/SamusChat`. Não são enviados tokens de login a esses servidores. Transferências incompletas não são disponibilizadas ao instalador. Arquivos temporários ficam apenas no cache privado `updates/`; mensagens e credenciais não são apagadas.

## Publicar uma nova versão

1. Incrementar `versionCode` e `versionName`; compilar e testar mantendo o mesmo applicationId e assinatura. Preservar as configurações cliente Google/Firebase existentes sem colocá-las no Git.
2. Criar uma release GitHub `v<versionName>` e enviar `SamusChat-<versionName>.apk` e seu checksum. Conferir que o asset está publicado antes de anunciar a versão.
3. Atualizar `latest.json` com `versionCode`, `versionName`, `apkUrl`, `sha256`, `sizeBytes`, `minSdk` e `notes`. O nome do asset e a tag devem corresponder exatamente à versão. Publicar o catálogo na branch estável somente após validar o download público.
4. Os aparelhos com o atualizador passam a encontrar a nova versão na próxima verificação. A troca do APK não exige migrar novamente o banco nem reiniciar o Render.

Essa implementação foi feita para distribuição direta por APK. Para uma futura edição na Google Play, remover `REQUEST_INSTALL_PACKAGES` e usar a distribuição da loja/Play In-App Updates, preservando a compatibilidade de pacote e assinatura conforme o cadastro na Play Console. A atualização automática da loja depende das preferências do usuário e das condições do aparelho.

Testes desta entrega: 99 testes Android aprovados, incluindo sete cenários do atualizador; build e lint aprovados. Instalação e telas do instalador em aparelho físico não foram exercitadas nesta rodada. O download interno pode ser interrompido se o Android encerrar o processo; nesse caso o usuário tenta novamente, sem risco de instalar um arquivo parcial.
