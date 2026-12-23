import { cameraSupported, screenCaptureSupport } from '../models/mediaCapabilities';
import { useSpeaking } from '../controllers/useSpeaking';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import type { CallController } from '../controllers/useCallController';
import type { VoiceRoomController } from '../controllers/useVoiceRoomController';
import type { ScreenPreferences } from '../controllers/useScreenPreferences';
import { AppearanceImage } from './Appearance';
import { ParticipantStatus } from './ParticipantStatus';
import { ScreenShareControls, ScreenShareFeedback, type ScreenFeedback } from './ScreenShareControls';

type IconName = 'mic' | 'camera' | 'screen' | 'phone' | 'gear' | 'eye' | 'expand';
function CallIcon({ name, off = false }: { name: IconName; off?: boolean }) {
  const paths: Record<IconName, ReactNode> = {
    camera: <><rect x="2" y="5" width="14" height="14" rx="2" /><path d="m16 10 6-4v12l-6-4" /></>,
    mic: <><rect x="9" y="2" width="6" height="12" rx="3" /><path d="M5 10v2a7 7 0 0 0 14 0v-2M12 19v3M8 22h8" /></>,
    screen: <><rect x="2" y="3" width="20" height="14" rx="2" /><path d="M8 21h8M12 17v4M8 10l4-4 4 4M12 6v8" /></>,
    phone: <path d="M3 16v-5c5-4 13-4 18 0v5h-5v-4a13 13 0 0 0-8 0v4Z" />,
    gear: <><path d="m10 2-.6 3-2 .9-2.6-1.5-2 3.4L5 10v3l-2.2 2.2 2 3.4 2.6-1.5 2 .9.6 3h4l.6-3 2-.9 2.6 1.5 2-3.4L19 13v-3l2.2-2.2-2-3.4-2.6 1.5-2-.9L14 2Z" /><circle cx="12" cy="11.5" r="3" /></>,
    eye: <><path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12Z" /><circle cx="12" cy="12" r="3" /></>,
    expand: <path d="M8 3H3v5M16 3h5v5M3 16v5h5M21 16v5h-5" />,
  };
  return <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{paths[name]}{off && <path d="m3 3 18 18" />}</svg>;
}
function Action({ label, icon, active, danger, disabled, off, onClick }: { label: string; icon: IconName; active?: boolean; danger?: boolean; disabled?: boolean; off?: boolean; onClick: () => void }) {
  return <button className={`call-action${active ? ' active' : ''}${danger ? ' danger' : ''}`} aria-label={label} title={label} aria-pressed={active} disabled={disabled} onClick={onClick}><CallIcon name={icon} off={off} /><span className="sr-only">{label}</span></button>;
}
function Media({ stream, muted = false, video = false }: { stream: MediaStream | null; muted?: boolean; video?: boolean }) {
  const ref = useRef<HTMLVideoElement>(null);
  const audio = useRef<HTMLAudioElement>(null);
  const [needsAudio, setNeedsAudio] = useState(false);
  const [needsVideo, setNeedsVideo] = useState(false);
  useEffect(() => {
    const el = audio.current; let active = true; setNeedsAudio(false);
    // Android negotiates screen video before it sends any frames. A combined
    // video element can wait for those frames and prevent microphone playback.
    const tracks = !muted ? stream?.getAudioTracks() ?? [] : [];
    if (el) {
      el.srcObject = tracks.length ? new MediaStream(tracks) : null;
      if (tracks.length) void el.play().catch(() => { if (active) setNeedsAudio(true); });
    }
    return () => { active = false; if (el) el.srcObject = null; };
  }, [stream, muted]);
  useEffect(() => {
    const el = ref.current; let active = true; setNeedsVideo(false);
    const tracks = video ? stream?.getVideoTracks() ?? [] : [];
    if (el) {
      el.srcObject = tracks.length ? new MediaStream(tracks) : null;
      if (tracks.length) void el.play().catch(() => { if (active) setNeedsVideo(true); });
    }
    return () => { active = false; if (el) el.srcObject = null; };
  }, [stream, video]);
  return <><audio ref={audio} autoPlay className="audio-only" />{video && <video ref={ref} muted autoPlay playsInline className="call-video" />}
    {needsAudio && <button className="primary media-play" onClick={() => { void audio.current?.play().then(() => setNeedsAudio(false)).catch(() => {}); }}>Ativar áudio</button>}
    {needsVideo && <button className="primary media-play" onClick={() => { void ref.current?.play().then(() => setNeedsVideo(false)).catch(() => {}); }}>Assistir à transmissão</button>}</>;
}
interface Participant { id: string; name: string; self?: boolean; avatarUrl?: string; stream?: MediaStream | null; sharing?: boolean; camera?: boolean; voice?: MediaStream | null; muted?: boolean; cameraEnabled?: boolean; screenSharing?: boolean; silent?: boolean; }
function ParticipantTile({ item, watching, focused, setFocused, fullscreen, theater, fill, setFill, toggleFullscreen }: { item: Participant; watching: boolean; focused: string | null; setFocused: (value: string | null) => void; fullscreen: string | null; theater: boolean; fill: boolean; setFill: (value: boolean) => void; toggleFullscreen: (element: HTMLElement) => Promise<void> }) {
  const speaking = useSpeaking(item.voice ?? item.stream, item.muted);
  const previewName = item.camera ? 'Sua câmera' : 'Sua transmissão';
  return <article data-participant-id={item.id} className={`call-tile${theater ? ' theater-mode' : ''}${speaking ? ' speaking' : ''}${item.sharing ? ' streaming' : ''}${item.self && item.sharing ? ' local-preview' : ''}${watching && item.id === focused ? ' focused' : ''}${fullscreen === item.id && fill ? ' fill-video' : ''}`} role={theater ? 'dialog' : undefined} aria-modal={theater ? true : undefined} aria-label={item.camera ? item.self ? 'Sua câmera' : `Câmera de ${item.name}` : item.self && item.sharing ? 'Sua transmissão' : item.name}>
      <Media stream={item.stream ?? null} muted={item.self || item.silent} video={item.sharing} />
      {!item.sharing && <div className="call-avatar">{item.avatarUrl ? <AppearanceImage url={item.avatarUrl} alt="" /> : item.name.slice(0, 2).toUpperCase()}</div>}
      <div className="call-tile-label"><span className="participant-photo">{item.avatarUrl && <AppearanceImage url={item.avatarUrl} alt={`Foto de ${item.name}`} />}</span><span>{item.self && item.sharing ? previewName : item.name}{item.self && !item.sharing ? ' · Você' : ''}</span>{speaking && <span className="speaking-label">Falando</span>}<ParticipantStatus muted={item.muted} cameraEnabled={item.cameraEnabled ?? item.camera} sharing={item.screenSharing ?? (item.sharing && !item.camera)} /></div>
      {item.sharing && <button className="stream-focus" aria-label={watching && item.id === focused ? 'Voltar à grade da ligação' : item.camera ? item.self ? 'Ampliar sua câmera' : `Ampliar câmera de ${item.name}` : item.self ? 'Ampliar sua transmissão' : `Assistir à transmissão de ${item.name}`} title="Ampliar vídeo" onClick={() => setFocused(watching && item.id === focused ? null : item.id)}><CallIcon name="expand" /></button>}
      {item.sharing && <>
        <button className="stream-fullscreen" aria-label={fullscreen === item.id ? 'Sair da tela cheia' : item.self ? 'Sua transmissão em tela cheia' : `Tela cheia da transmissão de ${item.name}`} title={fullscreen === item.id ? 'Sair da tela cheia' : 'Tela cheia'} onClick={event => { void toggleFullscreen(event.currentTarget.closest('article')!); }}><CallIcon name="expand" /></button>
        {fullscreen === item.id && <button className="stream-fill" aria-pressed={fill} onClick={() => setFill(!fill)}>{fill ? 'Mostrar imagem inteira' : 'Preencher tela (corta bordas)'}</button>}
      </>}
    </article>;
}

function Stage({ title, status, participants, participantCount = participants.length, preferences, locked, feedback, children }: { title: string; status: string; participants: Participant[]; participantCount?: number; preferences: ScreenPreferences; locked: boolean; feedback: ScreenFeedback; children: ReactNode }) {
  const stage = useRef<HTMLElement>(null);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [focused, setFocused] = useState<string | null>(null);
  const [fullscreen, setFullscreen] = useState<string | null>(null);
  const [fill, setFill] = useState(false);
  const [theater, setTheater] = useState<string | null>(null);
  const watching = participants.some(item => item.id === focused && item.sharing);
  useEffect(() => {
    const root = stage.current;
    const changed = () => {
      const element = document.fullscreenElement;
      const id = element instanceof HTMLElement && root?.contains(element) ? element.dataset.participantId ?? null : null;
      setFullscreen(id); if (!id) setFill(false);
    };
    document.addEventListener('fullscreenchange', changed);
    return () => {
      document.removeEventListener('fullscreenchange', changed);
      if (document.fullscreenElement && root?.contains(document.fullscreenElement)) void document.exitFullscreen?.().catch(() => {});
    };
  }, []);
  useEffect(() => {
    if (fullscreen && !participants.some(item => item.id === fullscreen && item.sharing)) void document.exitFullscreen().catch(() => {});
  }, [participants, fullscreen]);
  useEffect(() => {
    if (theater && !participants.some(item => item.id === theater && item.sharing)) setTheater(null);
  }, [theater, participants]);
  useEffect(() => {
    if (!theater) return;
    const expanded = stage.current?.querySelector<HTMLElement>('.theater-mode');
    expanded?.querySelector<HTMLButtonElement>('.stream-fullscreen')?.focus();
    function escape(event: KeyboardEvent) {
      if (event.key === 'Escape') { event.preventDefault(); setTheater(null); setFill(false); stage.current?.focus(); }
      if (event.key !== 'Tab') return;
      const buttons = [...(expanded?.querySelectorAll<HTMLButtonElement>('button:not([disabled])') ?? [])].filter(button => button.getClientRects().length > 0);
      const first = buttons[0], last = buttons.at(-1);
      if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus(); }
      else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus(); }
    }
    document.addEventListener('keydown', escape);
    return () => document.removeEventListener('keydown', escape);
  }, [theater]);
  async function toggleFullscreen(element: HTMLElement) {
    if (theater) { setTheater(null); setFill(false); return; }
    if (document.fullscreenElement === element) { await document.exitFullscreen?.(); return; }
    if (document.fullscreenEnabled && typeof element.requestFullscreen === 'function') {
      try { await element.requestFullscreen({ navigationUI: 'hide' }); return; } catch { /* Use the in-page expanded view when native fullscreen is unavailable. */ }
    }
    setTheater(element.dataset.participantId ?? null); setFill(false);
  }
  return <section ref={stage} tabIndex={-1} className={`call-panel call-stage${title === 'Canal de chamada' ? ' voice-room' : ''}${watching ? ' watching' : ''}`} aria-label={title}>
    <header className="call-stage-header"><div><strong>{status}</strong><span>{title} · {participantCount} participantes</span></div><span className="call-connection"><span className="status-dot" /> {title === 'Chamada' && status !== 'Em chamada' ? status : 'Voz conectada'}</span></header>
    <div className="call-tiles" style={watching ? { gridTemplateRows: `repeat(${Math.max(participants.length - 1, 1)},minmax(0,1fr))` } : undefined}>{participants.map(item => <ParticipantTile key={item.id} item={item} watching={watching} focused={focused} setFocused={setFocused} fullscreen={fullscreen ?? theater} theater={theater === item.id} fill={fill} setFill={setFill} toggleFullscreen={toggleFullscreen} />)}</div>
    <ScreenShareFeedback feedback={feedback} />
    <div className="call-toolbar" role="group" aria-label="Controles da ligação">{children}{screenCaptureSupport().supported && <Action label="Configurações da transmissão" icon="gear" onClick={() => setSettingsOpen(true)} />}</div>
    {!screenCaptureSupport().supported && <p className="call-capability-notice" role="status">{screenCaptureSupport().message}</p>}
    {settingsOpen && <ScreenShareControls preferences={preferences} locked={locked} close={() => setSettingsOpen(false)} />}
  </section>;
}

export function DirectCallPanel({ calls, contacts, preferences, email, name, avatarUrl }: { contacts: {email: string; username: string; avatarUrl?: string}[]; calls: CallController; preferences: ScreenPreferences; email: string; name: string; avatarUrl?: string }) {
  const capture = screenCaptureSupport();
  const call = calls.call; if (!call) return null;
  const peer = call.caller === email ? call.callee : call.caller;
  const contact = contacts.find(item => item.email === peer);
  const contactName = contact?.username ?? 'Participante';
  return <Stage title="Chamada" status={calls.status} preferences={preferences} locked={calls.sharing || calls.screenStarting} feedback={calls.feedback}
    participants={[{ id: 'self', name, self: true, avatarUrl, voice: calls.microphoneStream, muted: calls.muted, stream: calls.cameraPreview ?? calls.preview, sharing: !!(calls.cameraPreview ?? calls.preview), camera: calls.cameraEnabled, cameraEnabled: calls.cameraEnabled, screenSharing: calls.sharing }, { id: 'remote', name: contactName, avatarUrl: contact?.avatarUrl, stream: calls.remote, sharing: calls.remoteSharing || calls.remoteCamera, camera: calls.remoteCamera, muted: calls.remoteMuted, cameraEnabled: calls.remoteCamera, screenSharing: calls.remoteSharing }]}>
    {call.state === 'RINGING' && call.callee === email ? <><button className="primary call-accept" disabled={calls.busy} onClick={() => { void calls.accept(); }}>Aceitar</button><Action label="Recusar" icon="phone" danger onClick={() => { void calls.end(true); }} /></> : <>
      {calls.audioNotice && <span className="call-audio-notice" role="status">{calls.audioNotice}</span>}
      {calls.audioBlocked && <button onClick={calls.activateAudio}>Ativar áudio da transmissão</button>}
      <Action label={calls.talkKey ? `Segure ${calls.talkKey} para falar` : calls.muted ? 'Ativar microfone' : 'Silenciar microfone'} icon="mic" off={calls.muted} active={calls.muted} disabled={!!calls.talkKey || call.state === 'RINGING'} onClick={calls.toggleMute} />
      <Action label={calls.cameraEnabled ? 'Desligar câmera' : 'Ligar câmera'} icon="camera" off={!calls.cameraEnabled} active={calls.cameraEnabled} disabled={!cameraSupported() || calls.status !== 'Em chamada' || calls.cameraStarting || calls.screenStarting || calls.sharing} onClick={() => { void calls.toggleCamera(); }} />
      <Action label={calls.sharing ? 'Parar transmissão' : 'Compartilhar tela'} icon="screen" active={calls.sharing} disabled={!capture.supported || calls.status !== 'Em chamada' || calls.screenStarting || calls.cameraStarting || calls.cameraEnabled} onClick={() => { void calls.share(); }} />
      {calls.sharing && <Action label={calls.previewVisible ? 'Ocultar prévia' : 'Mostrar prévia'} icon="eye" active={calls.previewVisible} onClick={() => calls.setPreviewVisible(!calls.previewVisible)} />}
      <Action label="Encerrar chamada" icon="phone" danger onClick={() => { void calls.end(); }} />
    </>}
  </Stage>;
}
export function VoiceRoomPanel({ rooms, preferences, email, name, avatarUrl }: { rooms: VoiceRoomController; preferences: ScreenPreferences; email: string; name: string; avatarUrl?: string }) {
  const capture = screenCaptureSupport();
  const room = rooms.room; if (!room) return null;
  const participants: Participant[] = room.participants.flatMap(item => {
    const self = item.email === email, remote = rooms.remote.find(peer => peer.email === item.email);
    const screenVisible = self ? !!rooms.preview : !!remote?.sharing;
    const cameraVisible = self ? rooms.cameraEnabled : !!remote?.cameraEnabled;
    const cameraStream = self ? rooms.cameraPreview : remote?.cameraStream;
    const common = { name: self ? name : item.username, self, avatarUrl: self ? avatarUrl : item.avatarUrl, voice: self ? rooms.microphoneStream : remote?.stream, muted: self ? rooms.muted : remote?.muted ?? item.muted === true, cameraEnabled: self ? rooms.cameraEnabled : item.cameraEnabled === true || !!remote?.cameraEnabled, screenSharing: self ? rooms.sharing : item.sharing === true || !!remote?.sharing };
    const tiles: Participant[] = [{ ...common, id: item.email, stream: screenVisible ? self ? rooms.preview : remote?.stream : cameraVisible ? cameraStream : self ? null : remote?.stream, sharing: screenVisible || cameraVisible, camera: !screenVisible && cameraVisible }];
    if (screenVisible && cameraVisible) tiles.push({ ...common, id: `${item.email}:camera`, stream: cameraStream, sharing: true, camera: true, silent: true });
    return tiles;
  });
  return <Stage title="Canal de chamada" status={`${room.participants.length}/${room.capacity} participantes`} participantCount={room.participants.length} participants={participants} preferences={preferences} locked={rooms.sharing || rooms.screenStarting} feedback={rooms.feedback}>
    {rooms.videoNotice && <span className="call-audio-notice" role="status">{rooms.videoNotice}</span>}
    {rooms.audioNotice && <span className="call-audio-notice" role="status">{rooms.audioNotice}</span>}
    {rooms.reconnecting && <span className="call-audio-notice" role="status">Reconectando a mídia no canal…</span>}
    {rooms.audioBlocked && <button onClick={rooms.activateAudio}>Ativar áudio da transmissão</button>}
    <Action label={rooms.talkKey ? `Segure ${rooms.talkKey} para falar` : rooms.muted ? 'Ativar microfone do canal' : 'Silenciar microfone do canal'} icon="mic" off={rooms.muted} active={rooms.muted} disabled={!!rooms.talkKey} onClick={rooms.toggleMute} />
    <Action label={rooms.cameraEnabled ? 'Desligar câmera do canal' : 'Ligar câmera no canal'} icon="camera" off={!rooms.cameraEnabled} active={rooms.cameraEnabled} disabled={rooms.room?.canStream === false || !cameraSupported() || rooms.busy || rooms.cameraStarting || rooms.screenStarting} onClick={() => { void rooms.toggleCamera(); }} />
    {rooms.cameraEnabled && rooms.cameraDevices.length > 1 && <label>Câmera do canal<select aria-label="Câmera do canal" value={rooms.cameraDeviceId} disabled={rooms.cameraStarting || rooms.screenStarting} onChange={event => { void rooms.changeCamera(event.target.value); }}>{rooms.cameraDevices.map((device, index) => <option key={device.deviceId} value={device.deviceId}>{device.label || `Câmera ${index + 1}`}</option>)}</select></label>}
    <Action label={rooms.sharing ? 'Parar transmissão do canal' : 'Compartilhar tela no canal'} icon="screen" active={rooms.sharing} disabled={rooms.room?.canStream === false || !capture.supported || rooms.screenStarting || rooms.cameraStarting} onClick={() => { void rooms.share(); }} />
    {rooms.sharing && <Action label={rooms.previewVisible ? 'Ocultar prévia' : 'Mostrar prévia'} icon="eye" active={rooms.previewVisible} onClick={() => rooms.setPreviewVisible(!rooms.previewVisible)} />}
    <Action label="Sair do canal de chamada" icon="phone" danger onClick={() => { void rooms.leave(); }} />
  </Stage>;
}
