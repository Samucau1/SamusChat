import { pttEnabled, usePushToTalk } from './usePushToTalk';
import { DeviceAudioTransport, screenAudioChannelOptions } from '../models/deviceAudio';
import { applyRemoteAnswer } from '../models/remoteAnswer';
import { configureScreenReceiver } from '../models/screenReceiver';
import { captureMicrophone, rememberMicrophone } from '../models/microphone';
import { useScreenFeedback } from './useScreenFeedback';
import type { ScreenPreferences } from './useScreenPreferences';
import { useEffect, useRef, useState } from 'react';
import { ApiError, ApiRepository, type CallSession } from '../models/apiRepository';
import { constrainScreen, constrainSender, captureScreen, screenAudioWarning, screenShareError, preferEfficientEncoder } from '../models/screenShare';

const terminal = (state: string) => ['ENDED', 'DECLINED', 'EXPIRED'].includes(state);
export async function gathered(peer: RTCPeerConnection) {
  if (peer.iceGatheringState === 'complete') return;
  await new Promise<void>((resolve, reject) => {
    const finish = () => { clearTimeout(timer); peer.removeEventListener('icegatheringstatechange', changed); peer.removeEventListener('connectionstatechange', closed); };
    const changed = () => { if (peer.iceGatheringState === 'complete') { finish(); resolve(); } };
    const closed = () => { if (peer.connectionState === 'closed') { finish(); reject(new Error('Chamada encerrada.')); } };
    const timer = setTimeout(() => {
      finish();
      if (peer.connectionState !== 'closed' && /^a=candidate:/m.test(peer.localDescription?.sdp ?? '')) resolve();
      else reject(new Error('Não foi possível encontrar um caminho de mídia. Verifique a configuração TURN.'));
    }, 15000);
    peer.addEventListener('icegatheringstatechange', changed); peer.addEventListener('connectionstatechange', closed); changed();
  });
}
export function useCallController(api: ApiRepository, email: string, onError: (error: unknown) => void, preferences: ScreenPreferences) {
  const [call, setCall] = useState<CallSession | null>(null);
  const [status, setStatus] = useState('');
  const [muted, setMuted] = useState(false);
  const [sharing, setSharing] = useState(false);
  const [cameraEnabled, setCameraEnabled] = useState(false);
  const [cameraStarting, setCameraStarting] = useState(false);
  const [remoteCamera, setRemoteCamera] = useState(false);
  const [remoteMuted, setRemoteMuted] = useState<boolean | undefined>();
  const [cameraPreview, setCameraPreview] = useState<MediaStream | null>(null);
  const [screenStarting, setScreenStarting] = useState(false);
  const screenProfile = useRef(preferences.profile);
  const preferencesRef = useRef(preferences); preferencesRef.current = preferences;
  const [remoteSharing, setRemoteSharing] = useState(false);
  const [remote, setRemote] = useState<MediaStream | null>(null);
  const [preview, setPreview] = useState<MediaStream | null>(null);
  const [busy, setBusy] = useState(false);
  const [previewVisible, setPreviewVisible] = useState(false);
  const sharingWorking = useRef(false);
  const ref = useRef<CallSession | null>(null);
  const peer = useRef<RTCPeerConnection | null>(null);
  const microphone = useRef<MediaStream | null>(null);
  const screen = useRef<MediaStream | null>(null);
  const camera = useRef<MediaStream | null>(null);
  const placeholder = useRef<MediaStream | null>(null);
  const videoSender = useRef<RTCRtpSender | null>(null);
  const audio = useRef<DeviceAudioTransport | null>(null);
  const [audioBlocked, setAudioBlocked] = useState(false);
  const [audioNotice, setAudioNotice] = useState('');
  const [microphoneStream, setMicrophoneStream] = useState<MediaStream | null>(null);
  const talkKey = usePushToTalk(microphone, microphoneStream, setMuted);
  const control = useRef<RTCDataChannel | null>(null);
  useEffect(() => {
    if (control.current?.readyState === 'open') control.current.send(muted ? 'mic:muted' : 'mic:active');
  }, [muted]);
  const alive = useRef(true);
  const generation = useRef(0);
  const disconnectedAt = useRef(0);
  const retryAt = useRef(0);
  const refreshIceAt = useRef(0);
  const working = useRef(false);
  const recoverNow = useRef<() => void>(() => {});
  const recoveryTimer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const errorRef = useRef(onError); errorRef.current = onError;
  const feedback = useScreenFeedback(sharing, preferences.automatic, screenProfile, () => screen.current?.getVideoTracks()[0], () => videoSender.current ? [videoSender.current] : [], () => peer.current ? [peer.current] : []);
  function update(value: CallSession | null) { ref.current = value; if (alive.current) setCall(value); }
  function cleanup() {
    clearTimeout(recoveryTimer.current);
    if (alive.current) setRemoteMuted(undefined);
    audio.current?.close(); audio.current = null;
    disconnectedAt.current = retryAt.current = 0;
    generation.current++; peer.current?.close(); peer.current = null;
    for (const stream of [microphone.current, screen.current, placeholder.current, camera.current]) stream?.getTracks().forEach(track => track.stop());
    camera.current = null;
    if (alive.current) { setCameraEnabled(false); setCameraPreview(null); setRemoteCamera(false); }
    microphone.current = screen.current = placeholder.current = null; videoSender.current = null; control.current = null;
    if (alive.current) { setMicrophoneStream(null); setAudioBlocked(false); setAudioNotice(''); setRemote(null); setPreview(null); setPreviewVisible(false); setSharing(false); setRemoteSharing(false); setMuted(false); setStatus(''); }
  }
  function attach(channel: RTCDataChannel) {
    if (audio.current?.attach(channel)) return;
    if (channel.label !== 'call-control') { channel.close(); return; }
    control.current = channel;
    channel.onmessage = event => {
      if (!alive.current || control.current !== channel) return;
      if (['screen:on', 'screen:off'].includes(event.data)) setRemoteSharing(event.data === 'screen:on');
      if (['camera:on', 'camera:off'].includes(event.data)) setRemoteCamera(event.data === 'camera:on');
      if (['mic:muted', 'mic:active'].includes(event.data)) setRemoteMuted(event.data === 'mic:muted');
    };
    channel.onopen = () => {
      channel.send(screen.current ? 'screen:on' : 'screen:off');
      channel.send(camera.current ? 'camera:on' : 'camera:off');
      channel.send(microphone.current?.getAudioTracks()[0]?.enabled === false ? 'mic:muted' : 'mic:active');
    };
  }
  async function prepare(caller: boolean) {
    if (peer.current) return peer.current;
    if (!navigator.mediaDevices?.getUserMedia) throw new Error('Chamadas exigem HTTPS ou localhost e permissão para o microfone.');
    const currentGeneration = generation.current;
    audio.current ??= new DeviceAudioTransport(setAudioBlocked, setAudioNotice);
    void audio.current.activate().catch(() => setAudioBlocked(true));
    const stream = await captureMicrophone();
    if (!alive.current || currentGeneration !== generation.current) { stream.getTracks().forEach(track => track.stop()); throw new Error('Chamada encerrada.'); }
    if (pttEnabled()) { stream.getAudioTracks()[0].enabled = false; setMuted(true); }
    microphone.current = stream; setMicrophoneStream(stream);
    const iceServers = await api.ice();
    if (!alive.current || currentGeneration !== generation.current) throw new Error('Chamada encerrada.');
    refreshIceAt.current = Date.now() + 45 * 60000;
    const connection = new RTCPeerConnection({ iceServers }); peer.current = connection;
    connection.addTrack(stream.getAudioTracks()[0], stream);
    // Negotiate a video track up front, as the Android client does, so sharing
    // can replace the track without changing the one-off SDP API contract.
    const canvas = document.createElement('canvas'); canvas.width = 16; canvas.height = 9;
    const context = canvas.getContext('2d')!; context.fillStyle = '#1e1f22'; context.fillRect(0, 0, canvas.width, canvas.height);
    const blank = canvas.captureStream(1); placeholder.current = blank;
    blank.getVideoTracks()[0].enabled = false;
    videoSender.current = connection.addTrack(blank.getVideoTracks()[0], blank);
    preferEfficientEncoder(connection, videoSender.current, preferencesRef.current.hardware);
    connection.ondatachannel = event => attach(event.channel);
    if (caller) {
      attach(connection.createDataChannel('call-control'));
      attach(connection.createDataChannel('device-audio', screenAudioChannelOptions));
    }
    connection.ontrack = event => {
      if (!alive.current || peer.current !== connection) return;
      configureScreenReceiver(event.receiver);
      setRemote(previous => { const value = previous || new MediaStream(); if (!value.getTracks().some(track => track.id === event.track.id)) value.addTrack(event.track); return new MediaStream(value.getTracks()); });
    };
    connection.onconnectionstatechange = () => {
      if (!alive.current || peer.current !== connection) return;
      setStatus(connection.connectionState === 'connected' ? 'Em chamada' : connection.connectionState === 'disconnected' ? 'Conexão interrompida' : 'Conectando');
      if (['failed', 'disconnected'].includes(connection.connectionState)) {
        disconnectedAt.current ||= Date.now();
        setStatus('Reconectando…');
        clearTimeout(recoveryTimer.current);
        recoveryTimer.current = setTimeout(() => { if (peer.current === connection && ['failed','disconnected'].includes(connection.connectionState)) recoverNow.current(); }, 1000);
      } else if (connection.connectionState === 'connected') { disconnectedAt.current = 0; clearTimeout(recoveryTimer.current); }
    };
    return connection;
  }
  async function progress(value: CallSession) {
    if (terminal(value.state)) { cleanup(); update(null); return; }
    update(value);
    if (value.state === 'RINGING') { setStatus(value.caller === email ? 'Chamando…' : 'Chamada recebida'); return; }
    const currentGeneration = generation.current;
    const connection = peer.current;
    const restart = value.state === 'ACTIVE' && !value.answer;
    if (connection && (Date.now() >= refreshIceAt.current || restart && connection.signalingState === 'stable')) {
      const iceServers = await api.ice();
      if (peer.current !== connection) return;
      connection.setConfiguration({ ...connection.getConfiguration(), iceServers });
      refreshIceAt.current = Date.now() + 45 * 60000;
    }
    if (connection && value.answer && disconnectedAt.current && Date.now() - disconnectedAt.current >= 1000 && Date.now() >= retryAt.current) {
      retryAt.current = Date.now() + 20000;
      try { await api.callAction(value.id, 'restart', value.answer); }
      catch (error) { retryAt.current = Date.now() + 1000; throw error; }
      return;
    }
    if (value.caller === email && !value.offer) {
      const connection = await prepare(true);
      if (connection.signalingState !== 'have-local-offer') await connection.setLocalDescription(await connection.createOffer({ iceRestart: restart })); await gathered(connection);
      if (generation.current !== currentGeneration || !alive.current) return;
      const next = await api.callAction(value.id, 'offer', connection.localDescription!.sdp);
      if (generation.current === currentGeneration && alive.current) update(next);
    } else if (value.callee === email && value.offer && !value.answer) {
      const connection = await prepare(false);
      if (connection.remoteDescription?.sdp !== value.offer || !connection.localDescription) {
        await connection.setRemoteDescription({ type: 'offer', sdp: value.offer });
        await connection.setLocalDescription(await connection.createAnswer());
      } await gathered(connection);
      if (generation.current !== currentGeneration || !alive.current) return;
      const next = await api.callAction(value.id, 'answer', connection.localDescription!.sdp);
      if (generation.current === currentGeneration && alive.current) {
        update(next);
        if (connection.connectionState === 'connected') { disconnectedAt.current = 0; setStatus('Em chamada'); }
      }
    } else if (value.caller === email && value.answer && peer.current?.signalingState === 'have-local-offer') {
      await applyRemoteAnswer(peer.current, value.answer);
      if (peer.current?.connectionState === 'connected') { disconnectedAt.current = 0; setStatus('Em chamada'); }
    }
  }
  useEffect(() => {
    alive.current = true; let active = true; let timer: number;
    recoverNow.current = () => {
      if (!active || working.current || !ref.current) return;
      working.current = true;
      void progress(ref.current).catch(() => { if (active) setStatus('Reconectando…'); }).finally(() => { working.current = false; });
    };
    const tick = async () => {
      if (!active) return;
      if (!working.current) {
        working.current = true;
        const epoch = generation.current;
        try { const value = ref.current ? await api.call(ref.current.id) : (await api.calls()).find(item => item.channelId === null); if (active && generation.current === epoch && value) await progress(value); }
        catch (problem) { if (active && generation.current === epoch) { if (problem instanceof ApiError && [401, 403, 404].includes(problem.status)) { cleanup(); update(null); errorRef.current(problem); }
          else if (ref.current && peer.current?.connectionState !== 'connected') setStatus('Tentando reconectar…'); } }
        finally { working.current = false; }
      }
      if (active) timer = window.setTimeout(tick, 1000);
    };
    void tick();
    return () => { active = false; alive.current = false; clearTimeout(timer); const id = ref.current?.id; cleanup(); if (id) void api.callAction(id, 'end').catch(() => {}); };
  }, [api, email]);
  async function action(operation: () => Promise<void>) {
    setBusy(true);
    while (working.current && alive.current) await new Promise(resolve => setTimeout(resolve, 25));
    if (!alive.current) return;
    working.current = true;
    try { await operation(); }
    catch (problem) { const id = ref.current?.id; cleanup(); update(null); if (id) void api.callAction(id, 'end').catch(() => {}); errorRef.current(problem); }
    finally { working.current = false; if (alive.current) setBusy(false); }
  }
  async function invite(contact: string) { await action(async () => { const epoch = generation.current; await prepare(true); const value = await api.invite(contact); if (!alive.current || generation.current !== epoch) { await api.callAction(value.id, 'end'); return; } update(value); setStatus('Chamando…'); }); }
  async function accept() { const value = ref.current; if (!value) return; await action(async () => { const epoch = generation.current; await prepare(false); const next = await api.callAction(value.id, 'accept'); if (alive.current && generation.current === epoch) { update(next); setStatus('Conectando'); } }); }
  async function end(decline = false) {
    const id = ref.current?.id; cleanup(); update(null);
    if (id) try { await api.callAction(id, decline ? 'decline' : 'end'); } catch (problem) { errorRef.current(problem); }
  }
  function toggleMute() { if (pttEnabled()) return; const track = microphone.current?.getAudioTracks()[0]; if (track) { track.enabled = !track.enabled; setMuted(!track.enabled); } }
  async function stopCamera() {
    const stream = camera.current;
    camera.current = null;
    stream?.getTracks().forEach(track => track.stop());
    setCameraEnabled(false); setCameraPreview(null);
    if (control.current?.readyState === 'open') control.current.send('camera:off');
    await videoSender.current?.replaceTrack(placeholder.current?.getVideoTracks()[0] ?? null);
  }
  async function toggleCamera() {
    if (sharingWorking.current) return;
    const sender = videoSender.current;
    if (!sender || screen.current || peer.current?.connectionState !== 'connected') return;
    sharingWorking.current = true; setCameraStarting(true);
    const epoch = generation.current;
    let captured: MediaStream | undefined;
    try {
      if (camera.current) { await stopCamera(); return; }
      captured = await navigator.mediaDevices.getUserMedia({ audio: false, video: {
        width: { ideal: 1280 }, height: { ideal: 720 }, frameRate: { ideal: 30, max: 30 }, facingMode: 'user',
      } });
      const track = captured.getVideoTracks()[0];
      if (!track) throw new Error('A câmera não forneceu vídeo.');
      if (!alive.current || generation.current !== epoch || videoSender.current !== sender) return;
      await sender.replaceTrack(track);
      // Screen sharing may have left a lower frame rate on this sender.
      const parameters = sender.getParameters();
      for (const encoding of parameters.encodings ?? []) {
        encoding.maxFramerate = 30; encoding.maxBitrate = 2_500_000; encoding.scaleResolutionDownBy = 1;
      }
      await sender.setParameters(parameters);
      if (!alive.current || generation.current !== epoch || track.readyState === 'ended') return;
      camera.current = captured; setCameraPreview(captured); setCameraEnabled(true);
      track.onended = () => { if (camera.current === captured) void stopCamera().catch(errorRef.current); };
      if (control.current?.readyState === 'open') control.current.send('camera:on');
    } catch (problem) {
      if (alive.current && generation.current === epoch) {
        await stopCamera().catch(() => {});
        const name = problem instanceof DOMException ? problem.name : '';
        const messages: Record<string, string> = {
          NotAllowedError: 'Permita o acesso à câmera para ativar o vídeo.',
          NotFoundError: 'Nenhuma câmera foi encontrada neste dispositivo.',
          NotReadableError: 'Não foi possível abrir a câmera. Verifique se ela está em uso por outro aplicativo.',
        };
        errorRef.current(new Error(messages[name] ?? 'Não foi possível ativar a câmera. Tente novamente.'));
      }
    } finally {
      if (camera.current !== captured) captured?.getTracks().forEach(track => track.stop());
      sharingWorking.current = false;
      if (alive.current) setCameraStarting(false);
    }
  }
  async function stopSharing() {
    const sender = videoSender.current;
    audio.current?.stopCapture(); setAudioNotice('');
    const stream = screen.current;
    screen.current = null; stream?.getTracks().forEach(track => track.stop());
    setSharing(false); setPreview(null); setPreviewVisible(false);
    try { await sender?.replaceTrack(placeholder.current?.getVideoTracks()[0] || null); }
    catch (problem) { if (alive.current && peer.current?.connectionState !== 'closed') errorRef.current(problem); }
    if (control.current?.readyState === 'open') control.current.send('screen:off');
  }
  async function share() {
    if (sharingWorking.current || camera.current) return;
    sharingWorking.current = true;
    let captured: MediaStream | undefined;
    try {
      if (screen.current) { await stopSharing(); return; }
      const sender = videoSender.current; const currentGeneration = generation.current;
      if (!sender) return;
      const chosen = preferences.profile; preferences.choose(chosen.height, chosen.frameRate); screenProfile.current = chosen; setScreenStarting(true);
      const stream = await captureScreen(chosen);
      captured = stream;
      const track = stream.getVideoTracks()[0];
      if (!track) throw new Error('A captura não forneceu vídeo.');
      await constrainScreen(track, chosen);
      if (!alive.current || generation.current !== currentGeneration || sender !== videoSender.current) { stream.getTracks().forEach(track => track.stop()); return; }
      await sender.replaceTrack(track);
      await constrainSender(sender, chosen);
      if (!alive.current || generation.current !== currentGeneration || track.readyState === 'ended') { stream.getTracks().forEach(track => track.stop()); return; }
      screen.current = stream;
      try {
        const sending = await audio.current?.startCapture(stream);
        if (alive.current && generation.current === currentGeneration) setAudioNotice(screenAudioWarning(stream) ?? (sending ? 'Áudio da transmissão ativado' : 'Esta fonte veio sem áudio. No seletor, marque Compartilhar áudio ou escolha uma aba com som.'));
      } catch { if (alive.current) setAudioNotice('Não foi possível enviar o áudio da tela. Pare e selecione outra fonte com áudio.'); }
      if (!alive.current || generation.current !== currentGeneration || screen.current !== stream) return;
      track.onended = () => { if (screen.current === stream) void stopSharing(); };
      if (control.current?.readyState === 'open') control.current.send('screen:on');
      setSharing(true); setPreviewVisible(true); setPreview(stream);
    } catch (problem) {
      captured?.getTracks().forEach(track => track.stop());
      if (captured && alive.current) await stopSharing();
      if (alive.current && !(problem instanceof DOMException && problem.name === 'NotAllowedError')) errorRef.current(screenShareError(problem));
    } finally { sharingWorking.current = false; if (alive.current) setScreenStarting(false); }
  }
  async function changeMicrophone(id: string) {
    const currentGeneration = generation.current, previous = microphone.current;
    const sender = peer.current?.getSenders().find(item => item.track?.kind === 'audio');
    if (!previous || !sender) { rememberMicrophone(id); return; }
    const next = await captureMicrophone(id);
    if (generation.current !== currentGeneration || microphone.current !== previous) { next.getTracks().forEach(track => track.stop()); return; }
    next.getAudioTracks()[0].enabled = !pttEnabled() && previous.getAudioTracks()[0].enabled;
    try { await sender.replaceTrack(next.getAudioTracks()[0]); }
    catch (problem) { next.getTracks().forEach(track => track.stop()); throw problem; }
    if (generation.current !== currentGeneration) { next.getTracks().forEach(track => track.stop()); return; }
    microphone.current = next; setMicrophoneStream(next); rememberMicrophone(id); previous.getTracks().forEach(track => track.stop());
  }
  const activateAudio = () => { void audio.current?.activate().catch(() => setAudioBlocked(true)); };
  return { talkKey, cameraEnabled, cameraStarting, cameraPreview, remoteCamera, remoteMuted, toggleCamera, microphoneStream, changeMicrophone, audioBlocked, audioNotice, activateAudio, feedback, screenStarting, call, status, muted, sharing, remoteSharing, remote, preview: previewVisible ? preview : null, previewVisible, setPreviewVisible, busy, invite, accept, end, toggleMute, share };
}
export type CallController = ReturnType<typeof useCallController>;
