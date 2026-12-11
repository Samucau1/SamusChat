import { useEffect, useRef, useState } from 'react';
import type { ApiRepository, ApiServer, ServerBot } from '../models/apiRepository';

export function ServerBots({ api, server, close }: { api: ApiRepository; server: ApiServer; close(): void }) {
  const ref = useRef<HTMLDialogElement>(null); const working = useRef(false);
  const [bots, setBots] = useState<ServerBot[]>([]); const [name, setName] = useState(''); const [botId, setBotId] = useState('');
  const [install, setInstall] = useState(false); const [read, setRead] = useState(false); const [send, setSend] = useState(true);
  const [secret, setSecret] = useState<ServerBot | null>(null); const [confirmation, setConfirmation] = useState<{ bot: ServerBot; action: 'rotate' | 'revoke' | 'remove' } | null>(null);
  const [busy, setBusy] = useState(false); const [loading, setLoading] = useState(true); const [error, setError] = useState(''); const [notice, setNotice] = useState('');
  useEffect(() => { ref.current?.showModal(); let alive = true;
    void api.serverBots(server.id).then(value => { if (alive) setBots(value); }).catch(e => { if (alive) setError(e.message); }).finally(() => { if (alive) setLoading(false); });
    return () => { alive = false; };
  }, [api, server.id]);
  async function run(action: () => Promise<void>) {
    if (working.current) return; working.current = true; setBusy(true); setError(''); setNotice('');
    try { await action(); } catch (e) { setError(e instanceof Error ? e.message : 'Não foi possível atualizar os bots.'); }
    finally { working.current = false; setBusy(false); }
  }
  function update(bot: ServerBot) { setBots(items => [...items.filter(i => i.id !== bot.id), { ...bot, token: undefined }]); if (bot.token) setSecret(bot); }
  return <dialog ref={ref} className="server-management-dialog" aria-labelledby="server-bots-title" onCancel={e => { e.preventDefault(); if (!busy) close(); }}>
    <h2 id="server-bots-title">Bots e integrações</h2><p className="muted">Crie um bot para {server.name} e conecte seu programa Python usando o token. O código roda no seu computador ou hospedagem.</p>
    {error && <p className="error-notice" role="alert">{error}</p>}{notice && <p role="status">{notice}</p>}
    {secret?.token && <section className="bot-secret" aria-label="Credencial do bot"><h3>Token de {secret.name}</h3><p>Copie agora. O token não será exibido novamente. Guarde como variável de ambiente no seu programa Python.</p><label>Token secreto<input type="password" readOnly value={secret.token} autoComplete="off" onFocus={e => e.target.select()}/></label><button disabled={busy} onClick={() => void run(async () => { await navigator.clipboard.writeText(secret.token!); setNotice('Token copiado.'); })}>Copiar token</button><button onClick={() => setSecret(null)}>Ocultar token</button></section>}
    <div className="social-tabs"><button aria-pressed={!install} onClick={() => { setInstall(false); setConfirmation(null); }}>Criar bot</button><button aria-pressed={install} onClick={() => { setInstall(true); setConfirmation(null); }}>Instalar bot existente</button></div>
    <form onSubmit={e => { e.preventDefault(); void run(async () => { const bot = install ? await api.installServerBot(server.id, botId.trim(), read, send) : await api.createServerBot(server.id, name.trim(), read, send); update(bot); setName(''); setBotId(''); setNotice(install ? 'Instalação e permissões atualizadas.' : 'Bot criado e instalado. Copie o token para conectar seu Python.'); }); }}>
      {install ? <label>ID do bot<input required value={botId} maxLength={36} onChange={e => setBotId(e.target.value)} placeholder="ID fornecido pelo criador do bot"/></label> : <label>Nome do bot<input required maxLength={64} value={name} onChange={e => setName(e.target.value)} placeholder="Ex.: Assistente da comunidade"/></label>}
      <fieldset disabled={busy}><legend>Permissões nos canais de texto deste servidor</legend><label className="management-check"><input type="checkbox" checked={read} onChange={e => setRead(e.target.checked)}/>Ler mensagens e histórico</label><label className="management-check"><input type="checkbox" checked={send} onChange={e => setSend(e.target.checked)}/>Enviar mensagens</label></fieldset>
      {install && <p className="muted">Ao instalar, você autoriza o programa do criador a usar estas permissões em todos os canais de texto do servidor.</p>}
      <button className="primary" disabled={busy || loading || (!read && !send)}>{install ? 'Autorizar instalação' : 'Criar bot e gerar token'}</button>
    </form>
    <section className="management-section"><h3>Bots instalados</h3>{loading && <p role="status">Carregando bots…</p>}{!loading && !bots.length && <p className="muted">Nenhum bot instalado.</p>}
      <ul className="management-list">{bots.map(bot => <li key={bot.id}><div><strong>{bot.name} <span className="badge">BOT</span></strong><small>ID: {bot.id}</small><small>{bot.enabled ? 'Token ativo' : 'Token revogado'} · {bot.readMessages ? 'Pode ler' : 'Sem leitura'} · {bot.sendMessages ? 'Pode enviar' : 'Sem envio'}</small><div className="management-actions"><button disabled={busy} onClick={() => { setInstall(true); setBotId(bot.id); setRead(bot.readMessages); setSend(bot.sendMessages); setConfirmation(null); }}>Editar permissões</button>{bot.owner && <><button disabled={busy} onClick={() => setConfirmation({ bot, action: 'rotate' })}>Gerar novo token</button>{bot.enabled && <button disabled={busy} onClick={() => setConfirmation({ bot, action: 'revoke' })}>Revogar token</button>}</>}<button disabled={busy} onClick={() => setConfirmation({ bot, action: 'remove' })}>Remover bot</button></div></div></li>)}</ul>
      {confirmation && <section className="bot-confirmation" role="group" aria-label="Confirmar alteração do bot"><p>{confirmation.action === 'remove' ? `Remover ${confirmation.bot.name} deste servidor?` : `${confirmation.action === 'rotate' ? 'Substituir' : 'Revogar'} o token de ${confirmation.bot.name}? O token atual deixará de funcionar em todos os servidores onde o bot está instalado.`}</p><button disabled={busy} onClick={() => setConfirmation(null)}>Cancelar alteração</button><button className="danger" disabled={busy} onClick={() => void run(async () => { const { bot, action } = confirmation; if (action === 'remove') { await api.uninstallServerBot(server.id, bot.id); setBots(items => items.filter(i => i.id !== bot.id)); } else update(await api.botCredential(server.id, bot.id, action === 'revoke')); if (secret?.id === bot.id && action !== 'rotate') setSecret(null); setConfirmation(null); setNotice('Bot atualizado.'); })}>Confirmar alteração</button></section>}
    </section><div className="dialog-actions"><button disabled={busy} onClick={close}>Fechar</button></div>
  </dialog>;
}
