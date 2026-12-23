# SamusChat para Android

[Baixar SamusChat 1.6.1 beta](https://github.com/Samucau1/SamusChat/raw/refs/heads/deploy/render-free-beta/releases/android/SamusChat-1.6.1-beta.apk)

- Android 8.0 ou superior.
- Versão 1.6.1-beta, código 18, pacote `com.samuschat`.
- Servidor: https://samuschat-beta.onrender.com/.
- Instalação beta assinada com a mesma chave de desenvolvimento usada no APK já instalado nos testes.
- Não contém login ou senha de conta incorporados. Cada pessoa entra ou cria sua própria conta.

Baixe o APK no celular, abra o arquivo e confirme a instalação. Se solicitado, autorize a instalação pelo aplicativo usado para abrir o arquivo. Para atualizar uma instalação assinada com a mesma chave, instale por cima, sem desinstalar o aplicativo.

Depois de instalado, o acesso depende da internet do celular e da disponibilidade do servidor. O serviço gratuito pode demorar no primeiro acesso após ficar inativo.

O arquivo `SHA256SUMS.txt` permite conferir a integridade do download. No PowerShell: `Get-FileHash .\SamusChat-1.6.1-beta.apk -Algorithm SHA256`.

Esta versão inclui Pessoal, Comunidades e Trabalho e cinco novos temas: Aurora, Oceano, Floresta, Âmbar e Grafite. O piloto autorizado da equipe tem dez licenças, incluindo o dono; ele depende da versão correspondente da API.

O APK de distribuição passou pelo build debug, lint e 92 testes unitários, sem falhas. Usa a mesma assinatura do APK publicado anteriormente e preserva as configurações cliente existentes de Google/Firebase. A instalação e os fluxos reais no aparelho físico ainda precisam de validação; não é necessário desinstalar a versão assinada com a mesma chave.
