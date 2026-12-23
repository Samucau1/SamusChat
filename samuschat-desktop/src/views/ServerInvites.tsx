import { useEffect, useRef, useState } from 'react';
import type { ApiRepository, ApiServer, PublicProfile, ServerInvite } from '../models/apiRepository';
import { inviteUrl } from '../models/serverInvite';

export function InvitePreview({ api, token, close, accept }: { api: ApiRepository; token: string; close(): void; accept(token: string): Promise<boolean> }) {
  const ref = useRef<HTMLDialogElement>(null);
  const [invite, setInvite] = useState<ServerInvite | null>(null);
  const [error, setError] = useState(''); const [busy, setBusy] = useState(false);
  useEffect(() => {
    ref.current?.showModal(); let alive = true; const abort = new AbortController();
    void api.previewServerInvite(token, abort.signal).then(value => { if (alive) setInvite(value); })
      .catch(e => { if (alive) setError(e.message); });
    return () => { alive = false; abort.abort(); };
  }, [api, token]);
  return <dialog ref={ref} onCancel={event => { event.preventDefault(); if (!busy) close(); }} aria-labelledby="invite-preview-title">
    <h2 id="invite-preview-title">Convite para servidor</h2>
    {error && <p className="error-notice" role="alert">{error}</p>}
    {!invite && !error && <p role="status">Carregando convite…</p>}
    {invite && <><h3>{invite.serverName}</h3>{invite.description && <p>{invite.description}</p>}<p className="muted">{invite.member ? 'Você já participa deste servidor.' : 'Ao aceitar, você terá acesso aos canais deste servidor.'}</p><p className="muted">Válido até {new Date(invite.expiresAt).toLocaleString('pt-BR')}.</p></>}
    <div className="dialog-actions"><button disabled={busy} onClick={close}>Agora não</button>{invite && <button className="primary" disabled={busy} onClick={() => { if (busy) return; setBusy(true); setError(''); void accept(token).then(ok => { if (ok) close(); else setError('Não foi possível aceitar o convite. Ele pode ter expirado ou esgotado. Tente novamente ou peça outro link.'); }).finally(() => setBusy(false)); }}>{busy ? 'Aguarde…' : invite.member ? 'Abrir servidor' : 'Aceitar convite'}</button>}</div>
  </dialog>;
}

export function ServerInvites({ api, server, close }: { api: ApiRepository; server: ApiServer; close(): void }) {
  const ref = useRef<HTMLDialogElement>(null); const working = useRef(false);
  const [invites, setInvites] = useState<ServerInvite[]>([]); const [friends, setFriends] = useState<PublicProfile[]>([]);
  const [hours, setHours] = useState(24); const [maxUses, setMaxUses] = useState(25);
  const [link, setLink] = useState(''); const [currentId, setCurrentId] = useState('');
  const [busy, setBusy] = useState(false); const [loading, setLoading] = useState(true);
  const [error, setError] = useState(''); const [notice, setNotice] = useState(''); const [sent, setSent] = useState<string[]>([]);
  useEffect(() => { ref.current?.showModal(); let alive = true;
    void Promise.all([api.serverInvites(server.id), api.friends()]).then(([items, people]) => { if (alive) { setInvites(items); setFriends(people.filter(p => p.relationship === 'FRIEND')); } })
      .catch(e => { if (alive) setError(e.message); }).finally(() => { if (alive) setLoading(false); });
    return () => { alive = false; };
  }, [api, server.id]);
  async function run(action: () => Promise<void>) {
    if (working.current) return; working.current = true; setBusy(true); setError(''); setNotice('');
    try { await action(); } catch (e) { setError(e instanceof Error ? e.message : 'Não foi possível atualizar os convites.'); }
    finally { working.current = false; setBusy(false); }
  }
  return <dialog ref={ref} className="server-management-dialog" aria-labelledby="server-invites-title" onCancel={e => { e.preventDefault(); if (!busy) close(); }}>
    <h2 id="server-invites-title">Convidar amigos para {server.name}</h2><p className="muted">Crie um link e compartilhe com quem deseja trazer para o servidor.</p>
    {error && <p className="error-notice" role="alert">{error}</p>}{notice && <p role="status">{notice}</p>}
    <form onSubmit={e => { e.preventDefault(); void run(async () => { const invite = await api.createServerInvite(server.id, hours, maxUses); setLink(inviteUrl(invite.token!)); setCurrentId(invite.id); setSent([]); setInvites(items => [invite, ...items]); setNotice('Link criado. Copie agora ou envie aos seus amigos.'); }); }}>
      <div className="management-fields"><label>Validade<select value={hours} onChange={e => setHours(Number(e.target.value))}><option value={1}>1 hora</option><option value={24}>24 horas</option><option value={168}>7 dias</option></select></label><label>Limite de entradas<input type="number" min={1} max={100} required value={maxUses} onChange={e => setMaxUses(Number(e.target.value))}/></label></div>
      <button className="primary" disabled={busy || loading}>Criar link de convite</button>
    </form>
    {link && <section className="management-section"><label>Link do convite<input readOnly value={link} onFocus={e => e.target.select()}/></label><button disabled={busy} onClick={() => void run(async () => { await navigator.clipboard.writeText(link); setNotice('Link copiado.'); })}>Copiar link</button>
      <h3>Enviar por mensagem privada</h3>{!friends.length && <p className="muted">Adicione amigos para enviar o convite por aqui. Você também pode compartilhar o link fora do SamusChat.</p>}
      <ul className="management-list">{friends.map(friend => <li key={friend.publicId}><span>{friend.username}</span><button disabled={busy || sent.includes(friend.publicId)} onClick={() => void run(async () => { await api.send({ contact: friend.publicId }, `Venha participar do servidor ${server.name}!\n${link}`); setSent(items => [...items, friend.publicId]); setNotice(`Convite enviado para ${friend.username}.`); })}>{sent.includes(friend.publicId) ? 'Enviado' : `Convidar ${friend.username}`}</button></li>)}</ul>
    </section>}
    <section className="management-section"><h3>Gerenciar convites</h3><p className="muted">Links antigos não são exibidos novamente. Crie outro se precisar compartilhar de novo.</p>
      {loading && <p role="status">Carregando convites…</p>}
      <ul className="management-list">{invites.map(invite => { const active = !invite.revoked && new Date(invite.expiresAt).getTime() > Date.now() && invite.uses < invite.maxUses; return <li key={invite.id}><span><strong>{invite.uses}/{invite.maxUses} entradas</strong><small>{invite.revoked ? 'Revogado' : !active ? 'Expirado ou esgotado' : `Até ${new Date(invite.expiresAt).toLocaleString('pt-BR')}`}</small></span>{active && <button disabled={busy} onClick={() => void run(async () => { await api.revokeServerInvite(server.id, invite.id); setInvites(items => items.map(i => i.id === invite.id ? { ...i, revoked: true } : i)); if (currentId === invite.id) { setLink(''); setCurrentId(''); } setNotice('Convite revogado.'); })}>Revogar convite</button>}</li>; })}</ul>
    </section><div className="dialog-actions"><button disabled={busy} onClick={close}>Fechar</button></div>
  </dialog>;
}
