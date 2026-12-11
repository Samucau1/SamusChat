import { pttEnabled, usePushToTalk } from './usePushToTalk';
import { DeviceAudioTransport, screenAudioChannelOptions } from '../models/deviceAudio';
import { captureMicrophone, rememberMicrophone } from '../models/microphone';
import { useScreenFeedback } from './useScreenFeedback';
import type { ScreenPreferences } from './useScreenPreferences';
import { useEffect, useRef, useState } from 'react';
import { ApiError, ApiRepository, type CallSession, type VoiceRoom } from '../models/apiRepository';
import { constrainScreen, constrainSender, captureScreen, screenAudioWarning, screenShareError, preferEfficientEncoder } from '../models/screenShare';
import { gathered } from './useCallController';

interface Peer { connection: RTCPeerConnection; sender: RTCRtpSender; camera: RTCRtpTransceiver | null; stream: MediaStream; cameraStream: MediaStream; control?: RTCDataChannel; muted?: boolean; sharing: boolean; cameraEnabled: boolean; cameraPrimary: boolean; caller: boolean; id: string; upgrading: boolean; email: string; signaling: boolean; failed: boolean; disconnectedAt: number; }
export function useVoiceRoomController(api: ApiRepository, email: string, onError: (error: unknown) => void, preferences: ScreenPreferences) {
  const [room, setRoom] = useState<VoiceRoom | null>(null);
  const [busy, setBusy] = useState(false);
  const [muted, setMuted] = useState(false);
  const [sharing, setSharing] = useState(false);
  const [cameraEnabled, setCameraEnabled] = useState(false);
  const mediaState = useRef({ muted, cameraEnabled, sharing }); mediaState.current = { muted, cameraEnabled, sharing };
  const announcedMedia = useRef('');
  const [cameraStarting, setCameraStarting] = useState(false);
  const [cameraPreview, setCameraPreview] = useState<MediaStream | null>(null);
  const [cameraDevices, setCameraDevices] = useState<MediaDeviceInfo[]>([]);
  const [cameraDeviceId, setCameraDeviceId] = useState('');
  const [videoNotice, setVideoNotice] = useState('');
  const [preview, setPreview] = useState<MediaStream | null>(null);
  const [previewVisible, setPreviewVisible] = useState(false);
  const [screenStarting, setScreenStarting] = useState(false);
  const screenProfile = useRef(preferences.profile);
  const preferencesRef = useRef(preferences); preferencesRef.current = preferences;
  const [remote, setRemote] = useState<{ id: string; email: string; muted?: boolean; stream: MediaStream; sharing: boolean; cameraEnabled: boolean; cameraStream: MediaStream }[]>([]);
  const current = useRef<VoiceRoom | null>(null);
  const peers = useRef(new Map<string, Peer>());
  const videoCapabilities = useRef(new Set<string>());
  const retryAfter = useRef(new Map<string, number>());
  const microphone = useRef<MediaStream | null>(null);
  const blank = useRef<MediaStream | null>(null);
  const cameraBlank = useRef<MediaStream | null>(null);
  const screen = useRef<MediaStream | null>(null);
  const camera = useRef<MediaStream | null>(null);
  const audio = useRef<DeviceAudioTransport | null>(null);
  const [audioBlocked, setAudioBlocked] = useState(false);
  const [audioNotice, setAudioNotice] = useState('');
  const [reconnecting, setReconnecting] = useState(false);
  const [microphoneStream, setMicrophoneStream] = useState<MediaStream | null>(null);
  const talkKey = usePushToTalk(microphone, microphoneStream, setMuted);
  const refreshIceAt = useRef(0);
  const ice = useRef<RTCIceServer[]>([]);
  const epoch = useRef(0);
  const active = useRef(false);
  const working = useRef(false);
  const sharingWorking = useRef(false);
  const errorRef = useRef(onError); errorRef.current = onError;
  const feedback = useScreenFeedback(sharing, preferences.automatic, screenProfile, () => screen.current?.getVideoTracks()[0], () => [...peers.current.values()].map(item => item.sender), () => [...peers.current.values()].map(item => item.connection));
  const updateRemote = () => setRemote([...peers.current].map(([id, peer]) => ({ id, email: peer.email, muted: peer.muted, stream: new MediaStream(peer.stream.getTracks()), sharing: peer.sharing && !(peer.cameraEnabled && peer.cameraPrimary), cameraEnabled: peer.cameraEnabled,
    cameraStream: new MediaStream([...peer.stream.getAudioTracks(), ...(peer.cameraPrimary ? peer.stream : peer.cameraStream).getVideoTracks()]) })));
  useEffect(() => {
    for (const peer of peers.current.values()) if (peer.control?.readyState === 'open') peer.control.send(muted ? 'mic:muted' : 'mic:active');
  }, [muted]);
  const separateCamera = (peer: Peer) => !!peer.camera && ['sendrecv', 'sendonly'].includes(peer.camera.currentDirection ?? '');
  function videoStatus() {
    setVideoNotice(camera.current && screen.current && [...peers.current.values()].some(peer => peer.connection.connectionState === 'connected' && !separateCamera(peer))
      ? 'Alguns participantes recebem apenas a tela enquanto você transmite. Para receber câmera e tela juntas, use o SamusChat web atualizado.' : '');
  }
  function announceVideo(peer: Peer) {
    if (peer.control?.readyState !== 'open') return;
    // Legacy clients have one video slot and understand only screen:on/off.
    peer.control.send(screen.current || camera.current && !separateCamera(peer) ? 'screen:on' : 'screen:off');
    peer.control.send(separateCamera(peer) ? 'camera:secondary' : 'camera:primary');
    peer.control.send(camera.current && (separateCamera(peer) || !screen.current) ? 'camera:on' : 'camera:off');
  }
  async function applyVideo(peer: Peer) {
    const valid = () => active.current && peers.current.get(peer.id) === peer && peer.connection.signalingState !== 'closed';
    if (!valid()) return;
    const separate = separateCamera(peer);
    try {
      await peer.sender.replaceTrack((screen.current ?? (!separate ? camera.current : null) ?? blank.current)?.getVideoTracks()[0] ?? null);
      if (!valid()) return;
      if (separate) await peer.camera!.sender.replaceTrack(camera.current?.getVideoTracks()[0] ?? null);
      if (!valid()) return;
      const cameraSender = separate ? peer.camera!.sender : !screen.current && camera.current ? peer.sender : null;
      if (cameraSender?.track) {
        const parameters = cameraSender.getParameters();
        if (parameters.encodings?.length) {
          for (const encoding of parameters.encodings) { encoding.maxFramerate = 30; encoding.maxBitrate = 2_500_000; encoding.scaleResolutionDownBy = 1; }
          await cameraSender.setParameters(parameters);
        }
      }
      if (screen.current) await constrainSender(peer.sender, screenProfile.current);
      if (valid()) { announceVideo(peer); videoStatus(); }
    } catch (error) { if (valid()) throw error; }
  }
  function cleanup() {
    announcedMedia.current = '';
    audio.current?.close(); audio.current = null;
    epoch.current++;
    for (const peer of peers.current.values()) peer.connection.close();
    peers.current.clear(); retryAfter.current.clear(); videoCapabilities.current.clear();
    if (active.current) setReconnecting(false);
    for (const stream of [microphone.current, blank.current, cameraBlank.current, screen.current, camera.current]) stream?.getTracks().forEach(track => track.stop());
    microphone.current = blank.current = cameraBlank.current = screen.current = camera.current = null; current.current = null;
    sharingWorking.current = false;
    if (active.current) { setCameraEnabled(false); setCameraStarting(false); setScreenStarting(false); setCameraPreview(null); setCameraDevices([]); setCameraDeviceId(''); setVideoNotice(''); }
    if (active.current) { setMicrophoneStream(null); setAudioBlocked(false); setAudioNotice(''); setRoom(null); setRemote([]); setMuted(false); setSharing(false); setPreview(null); setPreviewVisible(false); }
  }
  async function leave() {
    const id = current.current?.channelId; cleanup();
    if (id !== undefined) try { await api.leaveCallRoom(id); } catch (problem) { if (active.current) errorRef.current(problem); }
  }
  function attach(peer: Peer, control: RTCDataChannel) {
    if (audio.current?.attach(control)) return;
    if (control.label !== 'call-control') { control.close(); return; }
    peer.control = control;
    control.onopen = () => { control.send('room-video:v2'); control.send(microphone.current?.getAudioTracks()[0]?.enabled === false ? 'mic:muted' : 'mic:active'); announceVideo(peer); };
    control.onmessage = event => {
      if (!active.current || peer.control !== control || ![...peers.current.values()].includes(peer)) return;
      if (event.data === 'room-video:v2') {
        videoCapabilities.current.add(peer.email);
        control.send('room-video:v2:ack'); return;
      }
      if (event.data === 'room-video:v2:ack') {
        // Only the offerer upgrades, after both sides have learned the capability.
        // Android/old web clients never see an unsolicited second video track.
        if (peer.caller && !peer.camera && !peer.upgrading && current.current) {
          peer.upgrading = true;
          void api.reconnectRoomPeer(current.current.channelId, peer.id).catch(() => { if (peers.current.get(peer.id) === peer) peer.failed = true; });
        }
        return;
      }
      if (['screen:on', 'screen:off'].includes(event.data)) peer.sharing = event.data === 'screen:on';
      if (['camera:on', 'camera:off'].includes(event.data)) peer.cameraEnabled = event.data === 'camera:on';
      if (['camera:primary', 'camera:secondary'].includes(event.data)) peer.cameraPrimary = event.data === 'camera:primary';
      if (['mic:muted', 'mic:active'].includes(event.data)) peer.muted = event.data === 'mic:muted';
      updateRemote();
    };
  }
  function prepare(session: CallSession): Peer {
    const existing = peers.current.get(session.id); if (existing) return existing;
    const otherEmail = session.caller === email ? session.callee : session.caller;
    const connection = new RTCPeerConnection({ iceServers: ice.current });
    const mic = microphone.current!; connection.addTrack(mic.getAudioTracks()[0], mic);
    const video = screen.current ?? blank.current!;
    const sender = connection.addTrack(video.getVideoTracks()[0], video);
    // addTrack makes this slot reusable when answering an incoming offer. A bare
    // addTransceiver would leave an extra unassociated slot on the answering peer.
    const cameraSender = videoCapabilities.current.has(otherEmail) ? connection.addTrack(cameraBlank.current!.getVideoTracks()[0], cameraBlank.current!) : null;
    const cameraTransceiver = cameraSender ? connection.getTransceivers().find(item => item.sender === cameraSender)! : null;
    preferEfficientEncoder(connection, sender, preferencesRef.current.hardware);
    const peer: Peer = { connection, sender, camera: cameraTransceiver, stream: new MediaStream(), cameraStream: new MediaStream(), sharing: false, cameraEnabled: false, cameraPrimary: true, caller: session.caller === email, id: session.id, upgrading: false, signaling: false, failed: false, disconnectedAt: 0, email: otherEmail };
    peers.current.set(session.id, peer);
    connection.ondatachannel = event => attach(peer, event.channel);
    if (session.caller === email) {
      attach(peer, connection.createDataChannel('call-control'));
      attach(peer, connection.createDataChannel('device-audio', screenAudioChannelOptions));
    }
    connection.ontrack = event => { if (active.current && peers.current.get(session.id) === peer) {
      configureScreenReceiver(event.receiver);
      const target = event.transceiver === peer.camera ? peer.cameraStream : peer.stream;
      if (!target.getTracks().some(track => track.id === event.track.id)) target.addTrack(event.track);
      updateRemote();
    } };
    connection.onconnectionstatechange = () => {
      if (!active.current || peers.current.get(session.id) !== peer) return;
      peer.disconnectedAt = connection.connectionState === 'disconnected' ? (peer.disconnectedAt || Date.now()) : 0;
      if (connection.connectionState === 'failed') peer.failed = true;
      if (connection.connectionState === 'connected') retryAfter.current.delete(peer.email);
      if (connection.connectionState === 'connected') void applyVideo(peer).catch(errorRef.current);
      if (['disconnected','failed'].includes(connection.connectionState)) setTimeout(() => {
        const snapshot = current.current;
        const latest = snapshot?.sessions.find(item => item.id === peer.id);
        if (!active.current || peers.current.get(peer.id) !== peer || peer.signaling || !snapshot || !latest || !['disconnected','failed'].includes(connection.connectionState)) return;
        peer.signaling = true;
        void signal(latest, peer, snapshot.channelId).catch(() => { peer.failed = true; retryAfter.current.set(peer.email, Date.now() + 1000); }).finally(() => { peer.signaling = false; });
      }, 1000);
    };
    return peer;
  }
  async function signal(session: CallSession, peer: Peer, channelId: number) {
    const { connection } = peer;
    const isCurrent = () => active.current && peers.current.get(session.id) === peer;
    if (peer.failed || (peer.disconnectedAt && Date.now() - peer.disconnectedAt >= 1000)) {
      if (Date.now() < (retryAfter.current.get(peer.email) ?? 0)) return;
      retryAfter.current.set(peer.email, Date.now() + 20000);
      const fresh = await api.ice();
      if (!isCurrent()) return;
      ice.current = fresh;
      await api.reconnectRoomPeer(channelId, session.id);
    } else if (session.caller === email && !session.offer) {
      if (!connection.localDescription) await connection.setLocalDescription(await connection.createOffer());
      await gathered(connection);
      if (isCurrent()) await api.callAction(session.id, 'offer', connection.localDescription!.sdp);
    } else if (session.callee === email && session.offer && !session.answer) {
      if (!connection.remoteDescription) await connection.setRemoteDescription({ type: 'offer', sdp: session.offer });
      if (!connection.localDescription) await connection.setLocalDescription(await connection.createAnswer());
      await gathered(connection);
      if (isCurrent()) await api.callAction(session.id, 'answer', connection.localDescription!.sdp);
    } else if (session.caller === email && session.answer && !connection.remoteDescription) {
      await connection.setRemoteDescription({ type: 'answer', sdp: session.answer });
    }
  }
  function sync(snapshot: VoiceRoom, generation: number) {
    current.current = snapshot; setRoom(snapshot);
    const sessions = snapshot.sessions.filter(item => !['ENDED', 'EXPIRED', 'DECLINED'].includes(item.state));
    for (const [id, peer] of peers.current) if (!sessions.some(item => item.id === id)) { peer.connection.close(); peers.current.delete(id); updateRemote(); videoStatus(); }
    for (const session of sessions) {
      if (!active.current || epoch.current !== generation) return;
      const peer = prepare(session);
      if (peer.signaling) continue;
      peer.signaling = true;
      void signal(session, peer, snapshot.channelId).catch(problem => {
        if (peers.current.get(session.id) !== peer) return;
        retryAfter.current.set(peer.email, Date.now() + 1000);
        if (!(problem instanceof ApiError) || [400, 409].includes(problem.status)) peer.failed = true;
      }).finally(() => { peer.signaling = false; });
    }
    setReconnecting([...peers.current.values()].some(peer => retryAfter.current.has(peer.email)));
  }
  useEffect(() => {
    active.current = true; let alive = true; let timer: number; let delay = 1000;
    const tick = async () => {
      if (!alive) return;
      if (!working.current && current.current) {
        working.current = true; const generation = epoch.current;
        try {
          const id = current.current.channelId;
          const snapshot = await api.callRoom(id).catch(problem => {
            if (alive && generation === epoch.current && problem instanceof ApiError && problem.message === 'Entre no canal primeiro') { announcedMedia.current = ''; return api.joinCallRoom(id); }
            throw problem;
          });
          const media = mediaState.current, key = JSON.stringify([id, media]);
          if (alive && generation === epoch.current && key !== announcedMedia.current) {
            await api.roomMedia(id, media);
            if (alive && generation === epoch.current) announcedMedia.current = key;
          }
          if (alive && generation === epoch.current && Date.now() >= refreshIceAt.current) {
            const fresh = await api.ice();
            if (alive && generation === epoch.current) {
              ice.current = fresh; refreshIceAt.current = Date.now() + 45 * 60000;
              for (const { connection } of peers.current.values()) connection.setConfiguration({ ...connection.getConfiguration(), iceServers: fresh });
            }
          }
          if (alive && generation === epoch.current) { sync(snapshot, generation); delay = 1000; }
        }
        catch (problem) {
          if (alive && generation === epoch.current && problem instanceof ApiError && [400, 401, 403, 404].includes(problem.status)) {
            cleanup(); errorRef.current(problem);
          } else delay = Math.min(delay * 2, 6000);
        }
        finally { working.current = false; }
      }
      if (alive) timer = window.setTimeout(tick, delay);
    };
    void tick();
    return () => { alive = false; active.current = false; clearTimeout(timer); const id = current.current?.channelId; cleanup(); if (id !== undefined) void api.leaveCallRoom(id).catch(() => {}); };
  }, [api, email]);
  async function join(id: number) {
    if (working.current || current.current) return;
    working.current = true; setBusy(true); const generation = epoch.current;
    let captured: MediaStream | undefined;
    try {
      audio.current = new DeviceAudioTransport(setAudioBlocked, setAudioNotice);
      void audio.current.activate().catch(() => setAudioBlocked(true));
      captured = await captureMicrophone();
      const config = await api.ice();
      if (!active.current || epoch.current !== generation) { captured.getTracks().forEach(track => track.stop()); return; }
      if (pttEnabled()) { captured.getAudioTracks()[0].enabled = false; setMuted(true); }
      microphone.current = captured; setMicrophoneStream(captured); ice.current = config; refreshIceAt.current = Date.now() + 45 * 60000;
      const canvas = document.createElement('canvas'); canvas.width = 16; canvas.height = 9; canvas.getContext('2d')?.fillRect(0, 0, 16, 9);
      blank.current = canvas.captureStream(1); blank.current.getVideoTracks()[0].enabled = false;
      cameraBlank.current = new MediaStream([blank.current.getVideoTracks()[0].clone()]);
      const result = await api.joinCallRoom(id);
      if (!active.current || epoch.current !== generation) { await api.leaveCallRoom(id); return; }
      sync(result, generation);
    } catch (problem) { captured?.getTracks().forEach(track => track.stop()); await leave(); if (active.current) errorRef.current(problem); }
    finally { working.current = false; if (active.current) setBusy(false); }
  }
  function toggleMute() { if (pttEnabled()) return; const track = microphone.current?.getAudioTracks()[0]; if (track) { track.enabled = !track.enabled; setMuted(!track.enabled); } }
  async function stopCamera() {
    const previous = camera.current; camera.current = null;
    previous?.getTracks().forEach(track => track.stop());
    if (active.current) { setCameraEnabled(false); setCameraPreview(null); }
    await Promise.allSettled([...peers.current.values()].map(applyVideo));
    videoStatus();
  }
  async function startCamera(deviceId = '', toggle = true) {
    if (sharingWorking.current || !current.current) return;
    sharingWorking.current = true; setCameraStarting(true);
    const generation = epoch.current, previous = camera.current;
    let captured: MediaStream | undefined;
    try {
      if (previous && toggle) { await stopCamera(); return; }
      await api.roomMedia(current.current.channelId,{...mediaState.current,cameraEnabled:true});
      captured = await navigator.mediaDevices.getUserMedia({ audio: false, video: {
        ...(deviceId ? { deviceId: { exact: deviceId } } : { facingMode: 'user' }),
        width: { ideal: 1280 }, height: { ideal: 720 }, frameRate: { ideal: 30, max: 30 },
      } });
      const track = captured.getVideoTracks()[0];
      if (!track || track.readyState !== 'live') throw new Error('A câmera não forneceu vídeo.');
      if (!active.current || epoch.current !== generation) return;
      camera.current = captured;
      await Promise.all([...peers.current.values()].map(applyVideo));
      if (!active.current || epoch.current !== generation || camera.current !== captured) return;
      previous?.getTracks().forEach(track => track.stop());
      setCameraPreview(captured); setCameraEnabled(true); setCameraDeviceId(track.getSettings().deviceId ?? deviceId);
      track.onended = () => { if (camera.current === captured) void stopCamera(); };
      const devices = await navigator.mediaDevices.enumerateDevices().catch(() => []);
      if (active.current && epoch.current === generation && camera.current === captured) setCameraDevices(devices.filter(item => item.kind === 'videoinput'));
    } catch (problem) {
      if (active.current && epoch.current === generation) {
        camera.current = previous;
        await Promise.allSettled([...peers.current.values()].map(applyVideo));
        const messages: Record<string, string> = {
          NotAllowedError: 'Permita o acesso à câmera para ativar o vídeo no canal.',
          NotFoundError: 'Nenhuma câmera foi encontrada neste dispositivo.',
          OverconstrainedError: 'A câmera selecionada não está disponível. Escolha outra câmera.',
          NotReadableError: 'Não foi possível abrir a câmera. Verifique se ela está em uso por outro aplicativo.',
        };
        errorRef.current(new Error(messages[problem instanceof DOMException ? problem.name : ''] ?? 'Não foi possível ativar a câmera no canal. Tente novamente.'));
      }
    } finally {
      if (camera.current !== captured) captured?.getTracks().forEach(track => track.stop());
      if (epoch.current === generation) {
        sharingWorking.current = false;
        if (active.current) setCameraStarting(false);
      }
    }
  }
  const toggleCamera = () => startCamera(cameraDeviceId);
  const changeCamera = (deviceId: string) => startCamera(deviceId, false);
  async function stopSharing() {
    audio.current?.stopCapture(); setAudioNotice('');
    const previous = screen.current; screen.current = null;
    previous?.getTracks().forEach(track => track.stop());
    setSharing(false); setPreview(null); setPreviewVisible(false);
    for (const peer of [...peers.current.values()]) {
      try { await applyVideo(peer); } catch { /* Peer may have left. */ }
    }
  }
  async function share() {
    if (sharingWorking.current || !current.current) return;
    sharingWorking.current = true; let captured: MediaStream | undefined;
    const generation = epoch.current;
    try {
      if (screen.current) { await stopSharing(); return; }
      const chosen = preferences.profile; preferences.choose(chosen.height, chosen.frameRate); screenProfile.current = chosen; setScreenStarting(true);
      captured = await captureScreen(chosen);
      const track = captured.getVideoTracks()[0];
      if (!track) throw new Error('A captura não forneceu vídeo.');
      await constrainScreen(track, chosen);
      if (!active.current || epoch.current !== generation) { captured.getTracks().forEach(track => track.stop()); return; }
      await api.roomMedia(current.current!.channelId,{...mediaState.current,sharing:true});
      screen.current = captured;
      for (const peer of peers.current.values()) {
        await applyVideo(peer);
      }
      try {
        const sending = await audio.current?.startCapture(captured);
        if (active.current && epoch.current === generation) setAudioNotice(screenAudioWarning(captured) ?? (sending ? 'Áudio da transmissão ativado' : 'Esta fonte veio sem áudio. No seletor, marque Compartilhar áudio ou escolha uma aba com som.'));
      } catch { if (active.current) setAudioNotice('Não foi possível enviar o áudio da tela. Pare e selecione outra fonte com áudio.'); }
      if (!active.current || epoch.current !== generation || screen.current !== captured) return;
      track.onended = () => { if (screen.current?.getVideoTracks()[0] === track) void stopSharing(); };
      setSharing(true); setPreview(captured); setPreviewVisible(true);
    } catch (problem) {
      captured?.getTracks().forEach(track => track.stop());
      if (active.current && epoch.current === generation) { await stopSharing(); if (!(problem instanceof DOMException && problem.name === 'NotAllowedError')) errorRef.current(screenShareError(problem)); }
    }
    finally { if (epoch.current === generation) { sharingWorking.current = false; if (active.current) setScreenStarting(false); } }
  }
  async function changeMicrophone(id: string) {
    const generation = epoch.current, previous = microphone.current;
    if (!previous) { rememberMicrophone(id); return; }
    const next = await captureMicrophone(id);
    if (generation !== epoch.current || microphone.current !== previous) { next.getTracks().forEach(track => track.stop()); return; }
    const track = next.getAudioTracks()[0]; track.enabled = !pttEnabled() && previous.getAudioTracks()[0].enabled;
    const changed: RTCRtpSender[] = [];
    try {
      for (const peer of peers.current.values()) {
        const sender = peer.connection.getSenders().find(item => item.track?.kind === 'audio');
        if (sender) { await sender.replaceTrack(track); changed.push(sender); }
      }
    } catch (problem) {
      await Promise.allSettled(changed.map(sender => sender.replaceTrack(previous.getAudioTracks()[0])));
      next.getTracks().forEach(track => track.stop()); throw problem;
    }
    if (generation !== epoch.current) { next.getTracks().forEach(track => track.stop()); return; }
    microphone.current = next; setMicrophoneStream(next); rememberMicrophone(id); previous.getTracks().forEach(track => track.stop());
  }
  const activateAudio = () => { void audio.current?.activate().catch(() => setAudioBlocked(true)); };
  return { talkKey, cameraEnabled, cameraStarting, cameraPreview, cameraDevices, cameraDeviceId, videoNotice, toggleCamera, changeCamera, reconnecting, microphoneStream, changeMicrophone, audioBlocked, audioNotice, activateAudio, feedback, screenStarting, room, busy, muted, sharing, remote, preview: previewVisible ? preview : null, previewVisible, setPreviewVisible, join, leave, toggleMute, share };
}
export type VoiceRoomController = ReturnType<typeof useVoiceRoomController>;
import { configureScreenReceiver } from '../models/screenReceiver';
