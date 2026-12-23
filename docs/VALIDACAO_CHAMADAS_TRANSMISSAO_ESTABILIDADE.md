# Validacao de chamadas, transmissao e estabilidade — 07/10/2026

Objetivo: executar os tres primeiros pontos antes de corrigir problemas do produto (etapa 4) e preparar beta (etapa 5). Este relatorio distingue testes executados de cenarios preparados ou pendentes.

**Atualizacao:** apos liberar espaco, a suite completa passou em dois emuladores em 08/10/2026. Veja os [resultados atuais, metricas e capturas](REGRESSAO_MIDIA_ESTABILIDADE_2026-10-08.md). As pendencias das tabelas abaixo descrevem a tentativa inicial de 07/10, preservada como historico; a validacao fisica e de operadora continua pendente.

## Resultado real desta sessao

| Ponto | Executado | Resultado e limite |
| --- | --- | --- |
| 1. Chamadas | Postman: convite, consulta, aceite, oferta, resposta, encerramento, idempotencia e aceite proibido ao chamador; sala com dois membros | Sinalizacao HTTP aprovada. Chamada entre dois clientes Android nao executada |
| 2. Transmissao | Build do app auxiliar de tom e preparo do roteiro de captura/recepcao | Midia, previa e audio nao validados nesta rodada |
| 3. Estabilidade | Roteiro ampliado com viva-voz, segundo plano, bloqueio de tela e interrupcao abrupta do peer | Execucao interrompida no preflight de clientes; cenarios de estabilidade nao aprovados |

API isolada com H2 em memoria e integracoes externas desativadas: **34 requisicoes e 73 verificacoes Postman aprovadas**, sem falhas. Essa evidência cobre regras e sinalizacao; SDP de teste nao comprova transporte WebRTC.

O APK `validation`, com pacote `com.samuschat.validation` e nome `SamusChat Teste`, compilou e passou **30 testes unitarios**, zero falhas ou erros. Foi preparado para instalacao separada, sem substituir o pacote normal. O app auxiliar `call-test-tone` tambem compilou. Nenhum APK foi instalado em celular fisico nesta rodada.

Ao concluir, o build debug normal foi restaurado para `http://10.0.2.2:8080/`, sem relay forcado; APK e 30 testes debug aprovados. API H2 e TURN temporarios foram encerrados, o encaminhamento de teste foi removido e os AVDs descartaveis foram removidos apos confirmar seus caminhos. Os logs das tentativas foram preservados.

O usuario informou ter dois Android, mas depois esclareceu que o segundo celular nao esta disponivel agora. O ADB identificou somente o emulador pessoal `emulator-5554`, sem celular fisico autorizado.

Foram tentados dois AVDs exclusivos de teste. A inicializacao normal falhou por espaco em disco: aproximadamente 5,6 GB disponiveis contra 7,37 GB exigidos para a particao de um AVD. A tentativa de segundo cliente em modo somente leitura foi rejeitada por conflito com a instancia existente. A inicializacao com imagens base pequenas avancou, mas os clientes ficaram offline enquanto a memoria livre caiu a aproximadamente 120 MB. As tentativas nao contam como teste aprovado do aplicativo.

O roteiro terminou com `passed=false` e erro `ADB transport failed repeatedly on emulator-5556`, antes de instalar ou limpar o aplicativo. Os processos extras criados nesta sessao foram encerrados para liberar memoria; a instancia pessoal foi preservada. Nao houve limpeza de conta ou dados pessoais.

## Matriz para a proxima execucao com dois clientes

Usar duas contas ficticias e registrar modelo, Android, build, rede, hora, logs e resultado por cenario. Capturas devem mostrar apenas conteudo de teste.

| ID | Acao | Evidencia/criterio | Estado atual |
| --- | --- | --- | --- |
| C01 | A liga; B aceita | Ambos em chamada; audio recebido nos dois sentidos; log sem crash | API aprovada; midia pendente |
| C02 | B recusa; inverter chamada | Convite removido e clientes disponiveis novamente | Pendente em Android |
| C03 | Silenciar/reativar, 25 ciclos | Silencio percebido; processo preservado; chamada continua | Pendente |
| C04 | Alternar viva-voz | Saida muda corretamente; verificar manualmente no celular | Pendente |
| C05 | Encerrar em cada lado | Peer sai da chamada; servico de midia liberado | API aprovada; Android pendente |
| T01 | Compartilhar tela com consentimento | Primeiro frame local e remoto, frames recebidos e imagem visivel | Pendente |
| T02 | Capturar audio permitido | Pacotes e amostras nao nulas no receptor | Pendente |
| T03 | App auxiliar bloqueia captura | Pacotes continuam; amostras nao nulas param de crescer | Pendente |
| T04 | Parar e reiniciar transmissao | Previa removida, novo consentimento e retomada da imagem | Pendente |
| T05 | Peer encerra durante captura | Captura/servico liberados, sem crash | Pendente |
| E01 | Home por 5 s, voltar | Peer permanece conectado; mesmo processo | Pendente |
| E02 | Bloquear tela por 5 s, desbloquear | Chamada continua; confirmar audio e estado | Pendente |
| E03 | Encerrar processo do cliente de teste | Peer encerra ou informa falha dentro da janela do roteiro (90 s); sem servico preso | Pendente |
| E04 | Wi-Fi para dados e retorno | Medir interrupcao/reconexao/encerramento; sem prometer reconexao automatica | Depende de celular e acesso externo |
| E05 | Perder toda a rede por 10/40 s | Registrar comportamento nos dois lados, timeout e liberacao de recursos | Depende da montagem de rede |
| E06 | Wi-Fi e operadora em aparelhos diferentes | Chamada e transmissao por TURN publico, evidencias de rede e midia | Depende do segundo celular e servidor |

O roteiro automatizado e voltado a emuladores com textos do Android em ingles e tela sem PIN. Em aparelhos fisicos, consentimento de captura e desbloqueio devem ser acompanhados pelo usuario. Nao executar resets do pacote normal em celulares pessoais.

## Reproduzir a parte automatizada de midia

Com dois clientes prontos, API descartavel e TURN corretamente configurado, a opcao abaixo usa somente o pacote separado. Para emuladores, o TURN local pode usar `10.0.2.2`; a API do APK validation usa `127.0.0.1` por encaminhamento TCP.

```powershell
$taskAdb = '.\.android-sdk\platform-tools\adb.exe'
& $taskAdb -s SERIAL_A reverse tcp:8081 tcp:8081
& $taskAdb -s SERIAL_B reverse tcp:8081 tcp:8081
powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts/test-calls-emulator.ps1 `
  -Adb $taskAdb -Caller SERIAL_A -Callee SERIAL_B `
  -Prepare -IsolatedApp -AppPackage com.samuschat.validation
```

O roteiro exige dois clientes distintos e conectados antes de preparar contas ou instalar APKs. `-IsolatedApp` aceita apenas `com.samuschat.validation`; o preparo limpa apenas os dados desse pacote de teste. Instala tambem `com.samuschat.calltest` como fonte de midia. TURN USB em celulares ainda exige configuracao especifica; os comandos acima nao validam operadora.

## Web móvel e acessibilidade — 25/11/2026

A interface web usa a área inteira para a conversa em celulares e tablets estreitos. Conversas, servidores e configurações ficam em um menu lateral com botão de abertura de 44 px, controle de foco, fechamento por Escape e isolamento do conteúdo de fundo. O perfil e os temas continuam acessíveis nesse menu; a escolha de microfone fica nas configurações. No desktop, as colunas de navegação permanecem visíveis.

O layout considera altura dinâmica, áreas seguras e redução da área útil pelo teclado, com fontes de 16 px nos campos e alvos de toque de pelo menos 44 px nos controles principais. O rascunho é mantido ao redimensionar a janela. O compartilhamento recebido pode ser ampliado na página quando não há tela cheia nativa, com saída visível, foco preso nos controles da visualização ampliada, Escape e alternância entre imagem inteira e preenchimento com corte.

O suporte ao envio de tela é detectado pela presença de `getDisplayMedia` e por contexto seguro, sem bloquear a reprodução dos vídeos recebidos por essa mesma condição. Quando a API está ausente, a interface informa a limitação e desabilita o envio. No Android, o aplicativo nativo continua sendo a alternativa para compartilhar a própria tela. Câmera e microfone dependem de HTTPS, APIs disponíveis e permissões do usuário. A visualização mantém `playsInline` e oferece um botão para ativar reprodução quando o navegador exige um gesto. Essas verificações não contornam permissões nem acrescentam captura a navegadores sem suporte. [Captura de tela](https://developer.mozilla.org/en-US/docs/Web/API/MediaDevices/getDisplayMedia), [câmera e microfone](https://developer.mozilla.org/en-US/docs/Web/API/MediaDevices/getUserMedia).

Validação automatizada em Edge/Chromium com emulação de tamanho e toque: larguras de 320, 390 e 768 px, paisagem em 844 × 390, menu por teclado, configurações e perfil, rascunho com altura reduzida, vídeo recebido sem API de envio, liberação de reprodução por gesto, ampliação sem fullscreen nativo e recepção em canal de chamada. A regressão de tela cheia nativa do desktop também é exercitada. Os testes simulam mídia e respostas de API; não demonstram conexão WebRTC entre celulares físicos, desempenho em rede móvel ou comportamento de todos os teclados e versões de Safari/Chrome.

Antes do aceite em produção, conferir em Android e iPhone reais: navegação por toque e leitor de tela, zoom, teclado, rotação, permissões de câmera/microfone, áudio recebido, transmissão recebida em chamada e canal e retorno da visualização ampliada. Usar a URL HTTPS; abrir o endereço HTTP de uma máquina da rede local não equivale a `localhost` do próprio telefone. As alterações estão locais e ainda não foram publicadas no Render.

## Exclusão do áudio do próprio SamusChat na transmissão web — 28/11/2026

O usuário relatou uma sessão de algumas horas entre estados diferentes, com conversa e transmissão de vídeo funcionando, mas com a voz do interlocutor voltando pelo áudio do sistema do transmissor. Esse relato é uma evidência de uso, sem medição instrumentada da transmissão de vídeo nessa sessão.

A captura web agora solicita `restrictOwnAudio: true`, mantendo `systemAudio: include`, `windowAudio: system` e a reprodução local. Antes de disponibilizar o áudio ao transporte, verifica `getSettings().restrictOwnAudio`; quando necessário e suportado, tenta aplicar a restrição obrigatória na faixa já capturada. Se a exclusão não for confirmada em todas as faixas de áudio, encerra e remove essas faixas, mantém o vídeo e informa que o áudio do sistema foi desativado. O microfone da conversa é independente. A regra é compartilhada por chamadas individuais e salas.

A exclusão oferecida pela API é do áudio produzido pelo documento/aba que iniciou a captura, incluindo vozes e transmissões reproduzidas nessa aba. Não é um filtro de todo o navegador nem de todas as abas do mesmo site. A disponibilidade de áudio do sistema continua dependendo do navegador, sistema operacional, fonte selecionada e consentimento. O Android já usa `excludeUid(Process.myUid())` na captura nativa; não foi alterado nesta correção. Referências: [restrição de áudio próprio na especificação](https://www.w3.org/TR/screen-capture/#dom-mediatrackconstraintset-restrictownaudio), [suporte anunciado no Chrome 141](https://developer.chrome.com/release-notes/141#support_restrictownaudio).

Validação local: `npm run build` aprovado; `npx playwright test tests/screen-policy.spec.ts tests/device-audio.spec.ts` com 17 testes aprovados. A cobertura inclui exclusão confirmada, aplicação obrigatória posterior à seleção, recurso ausente, restrição ignorada/recusada, mistura de faixas protegidas e desprotegidas e fonte somente com vídeo. Também verifica que a seleção começa dentro do gesto original e que o transporte não envia a fonte cujo áudio foi bloqueado. O teste de loopback de áudio sintético continuou aprovado. Os comandos precisaram executar fora do sandbox porque o esbuild não conseguiu resolver os diretórios ancestrais sob a restrição de acesso.

O aceite acústico deve usar duas pessoas com fones, primeiro em chamada individual e depois em sala: transmitir tela inteira com áudio, reproduzir um vídeo em outro aplicativo/aba e confirmar que o receptor ouve o vídeo e não ouve sua própria voz retornando. Repetir compartilhando janela, com transmissões simultâneas e após parar/reiniciar a captura. Em navegador sem confirmação de exclusão, conferir o aviso, vídeo ativo e conversa preservada, sem envio do áudio do sistema. Os testes automatizados simulam a confirmação e a recusa da restrição; não substituem esse aceite real nem demonstram que o navegador filtrou corretamente o som. A alteração precisa ser publicada para atingir a versão hospedada.

## Etapa 1 — Câmera nos canais de chamada dos servidores — 28/11/2026

A interface web passa a oferecer ligar/desligar câmera no canal de chamada, prévia local e seleção do dispositivo quando houver mais de uma câmera autorizada. Câmera e tela são fontes independentes entre clientes web atualizados: ambas podem aparecer na grade, ser ampliadas e ser interrompidas separadamente. O contador continua mostrando pessoas, não a quantidade de vídeos. O segundo vídeo de uma pessoa não reproduz novamente o microfone.

As conexões começam com o contrato de vídeo único já usado pelo Android e pelo web anterior. O canal de controle anuncia `room-video:v2` e confirma a capacidade nos dois sentidos. Só o lado que criou a oferta solicita uma atualização do vínculo, pelo endpoint de reconexão existente, para negociar duas faixas com outro cliente atualizado. A capacidade conhecida permanece durante as reconexões da mesma sala. Não há mudança de banco de dados ou contrato REST. Clientes sem essa capacidade continuam com uma única faixa: recebem câmera quando não há tela e recebem a tela quando as duas estão ligadas. O transmissor é informado dessa limitação. A compatibilidade automatizada não substitui a validação com APK físico.

Captura de câmera: vídeo em até 30 fps, resolução ideal de 1280×720 e limite de envio de 2,5 Mbps por vínculo; adaptação de rede/encoder pode reduzir a resolução recebida. A captura não solicita outro microfone. Permissão negada ou troca de câmera malsucedida preserva a voz e, quando existente, a câmera anterior. Desligar ou sair encerra as faixas; uma permissão liberada depois da saída é descartada e não reativa a câmera em outra entrada. A câmera e a tela locais permanecem disponíveis para quem entra depois e para os vínculos reconstruídos após falha.

Validação local: `npm run build` aprovado e 39 testes aprovados com `npx playwright test tests/room-camera.spec.ts tests/camera.spec.ts tests/screen-policy.spec.ts tests/device-audio.spec.ts tests/fullscreen.spec.ts tests/mobile-web.spec.ts`. Os testes de `room-camera.spec.ts` usam três controladores com sinalização em memória e conexões WebRTC reais de loopback. Cobrem câmera e tela simultâneas, vídeo recebido, áudio sem duplicação, entrada tardia, reconexão, permissão negada, troca de dispositivo simulada, término da captura e vídeo único sem anúncio de capacidade. A mídia de câmera é sintética e a seleção de múltiplas câmeras é simulada. Isso não mede latência entre estados, qualidade de webcam física ou disponibilidade TURN. A captura da grade com tela e câmera foi inspecionada visualmente.

Aceite após o deploy: atualizar as páginas dos dois participantes, entrar no mesmo canal de chamada e conferir câmera em ambos os sentidos. Transmitir a tela sem desligar a câmera, ampliar os dois vídeos e parar cada fonte separadamente. Entrar com uma terceira conta durante a transmissão, testar permissão negada, câmera ocupada e sair com a autorização pendente. Conferir também a recepção pelo Android instalado e a continuidade do áudio sem retorno da própria voz. Cargos personalizados, moderação e novas opções de personalização ficam para commits posteriores.

## Evidencias locais

- `logs/media-study-postman.json` e `logs/media-study-postman.log`: 34 requisicoes/73 verificacoes.
- `samuschat-android/app/build/physical-validation-build.log` e `test-results/testValidationUnitTest/`: build e 30 testes.
- `samuschat-android/app/build/media-study-build.log`: APK auxiliar de midia.
- `samuschat-android/app/build/call-e2e/result.json` e `logs/media-study-e2e.log`: preflight reprovado.
- `logs/SamusChat_Midia_A.stdout.log`, `logs/SamusChat_Midia_B.stdout.log` e `logs/media-readonly.stdout.log`: tentativas de boot.

Logs, APKs, contas ficticias e AVDs nao entram no Git. O relatorio registra a evidencia, sem substituir testes fisicos por testes unitarios. O [estudo de hospedagem, testes em celulares e atualizacoes](ESTUDO_HOSPEDAGEM_CELULARES_ATUALIZACOES.md) descreve como resolver a montagem para a proxima rodada; as etapas 4 e 5 nao foram iniciadas.
