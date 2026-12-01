import { test, expect, type Page } from '@playwright/test';

async function room(page: Page, legacy = false) {
  await page.context().grantPermissions(['microphone', 'camera']);
  await page.route('**/api/auth/google/config', route => route.fulfill({ json: { success: true, data: { enabled: false } } }));
  await page.goto('/');
  await page.evaluate(async legacy => {
    const reactPath = '/node_modules/.vite/deps/react.js', domPath = '/node_modules/.vite/deps/react-dom_client.js';
    const controllerPath = '/src/controllers/useVoiceRoomController.ts', panelPath = '/src/views/CallStage.tsx';
    const profilePath = '/src/models/screenShare.ts';
    const react = await import(reactPath), dom = await import(domPath);
    const { useVoiceRoomController } = await import(controllerPath), { VoiceRoomPanel } = await import(panelPath);
    const { screenProfile } = await import(profilePath);
    const React = react.default ?? react, { createRoot } = dom.default ?? dom;
    const probe = (window as any).roomProbe = { controllers: {}, errors: [], peers: [], screens: [], serial: 0, restarts: 0 };
    const members = new Set<string>(), sessions: any[] = [];
    const mediaStates = new Map<string, any>();
    window.RTCPeerConnection = class extends RTCPeerConnection {
      constructor(config?: RTCConfiguration) {
        super(config); probe.peers.push(this);
        if (legacy) {
          const create = this.createDataChannel.bind(this);
          this.createDataChannel = (label, options) => {
            const channel = create(label, options);
            const send = channel.send.bind(channel);
            // A legacy renderer does not advertise support for separate camera video.
            (channel as any).send = (data: any) => { if (data !== 'room-video:v2') send(data); };
            return channel;
          };
          this.addEventListener('datachannel', event => {
            const send = event.channel.send.bind(event.channel);
            (event.channel as any).send = (data: any) => { if (data !== 'room-video:v2') send(data); };
          });
        }
      }
    };
    const snapshot = (email: string) => ({ channelId: 51, capacity: 6,
      participants: [...members].map(email => ({ email, username: email, ...mediaStates.get(email) })),
      sessions: sessions.filter(session => [session.caller, session.callee].includes(email)).map(session => ({ ...session })) });
    const apis = Object.fromEntries(['alice', 'bob', 'carol'].map(email => [email, {
      ice: async () => [],
      roomMedia: async (_id: number, state: any) => { mediaStates.set(email, state); return true; },
      joinCallRoom: async () => {
        for (const other of members) if (other !== email && !sessions.some(s => s.state !== 'ENDED' && [s.caller, s.callee].includes(email) && [s.caller, s.callee].includes(other)))
          sessions.push({ id: `room-${++probe.serial}`, caller: email, callee: other, channelId: 51, state: 'CONNECTING' });
        members.add(email); return snapshot(email);
      },
      callRoom: async () => snapshot(email),
      leaveCallRoom: async () => { members.delete(email); sessions.filter(s => [s.caller, s.callee].includes(email)).forEach(s => s.state = 'ENDED'); },
      callAction: async (id: string, action: string, sdp: string) => {
        const session = sessions.find(s => s.id === id); session[action] = sdp;
        if (action === 'answer') session.state = 'ACTIVE'; return { ...session };
      },
      reconnectRoomPeer: async (_channel: number, id: string) => {
        const previous = sessions.find(s => s.id === id);
        if (previous.state !== 'ENDED') { previous.state = 'ENDED'; probe.restarts++;
          sessions.push({ id: `room-${++probe.serial}`, caller: previous.caller, callee: previous.callee, channelId: 51, state: 'CONNECTING' }); }
        return snapshot(email);
      },
    }]));
    const preferences = { profile: screenProfile(750, 30), automatic: true, hardware: null, choose() {} };
    const container = document.createElement('div');
    container.style.cssText = 'position:fixed;inset:0;z-index:10000;background:#111;overflow:auto'; document.body.append(container);
    function Client({ email }: { email: string }) {
      const rooms = useVoiceRoomController(apis[email], email, (error: Error) => probe.errors.push(error.message), preferences);
      probe.controllers[email] = rooms;
      return React.createElement('div', { 'data-client': email }, React.createElement(VoiceRoomPanel, { rooms, preferences, email, name: email }));
    }
    const root = createRoot(container);
    root.render(React.createElement(React.Fragment, null, ...['alice', 'bob', 'carol'].map(email => React.createElement(Client, { key: email, email }))));
    const nativeCapture = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
    probe.capture = nativeCapture;
    navigator.mediaDevices.getDisplayMedia = async () => {
      const canvas = document.createElement('canvas'); canvas.width = 1334; canvas.height = 750;
      const paint = canvas.getContext('2d')!;
      const timer = setInterval(() => { paint.fillStyle = `hsl(${performance.now() % 360} 60% 40%)`; paint.fillRect(0, 0, canvas.width, canvas.height); }, 33);
      const stream = canvas.captureStream(30); probe.screens.push(stream);
      const track = stream.getVideoTracks()[0], stop = track.stop.bind(track);
      track.stop = () => { clearInterval(timer); stop(); };
      return stream;
    };
    probe.close = () => { root.unmount(); container.remove(); probe.screens.forEach((s: MediaStream) => s.getTracks().forEach(t => t.stop())); };
  }, legacy);
  await expect.poll(() => page.evaluate(() => Object.keys((window as any).roomProbe.controllers).length)).toBe(3);
  await page.evaluate(() => (window as any).roomProbe.controllers.alice.join(51));
}

async function join(page: Page, email: string) {
  await page.evaluate(email => (window as any).roomProbe.controllers[email].join(51), email);
  await expect.poll(() => page.evaluate(() => (window as any).roomProbe.peers.filter((p: RTCPeerConnection) => p.signalingState !== 'closed')
    .every((p: RTCPeerConnection) => p.connectionState === 'connected')), { timeout: 20000 }).toBe(true);
  await expect.poll(() => page.evaluate(() => {
    const peers = (window as any).roomProbe.peers.filter((p: RTCPeerConnection) => p.signalingState !== 'closed');
    return peers.every((p: RTCPeerConnection) => p.connectionState === 'connected' && p.signalingState === 'stable');
  }), { timeout: 20000 }).toBe(true);
}

test.afterEach(async ({ page }, info) => {
  if (info.status !== info.expectedStatus) {
    const diagnostics = await page.evaluate(async () => {
      const p = (window as any).roomProbe;
      return { errors: p.errors, controllers: Object.fromEntries(Object.entries(p.controllers).map(([id, c]: [string, any]) => [id, {
        camera: c.cameraEnabled, remote: c.remote.map((r: any) => ({ email: r.email, sharing: r.sharing, camera: r.cameraEnabled, video: r.stream.getVideoTracks().map((t: MediaStreamTrack) => t.id), cameraVideo: r.cameraStream.getVideoTracks().map((t: MediaStreamTrack) => t.id) }))
      }])), peers: await Promise.all(p.peers.map(async (pc: RTCPeerConnection) => ({ state: pc.connectionState,
        transceivers: pc.getTransceivers().map(t => ({ mid: t.mid, direction: t.currentDirection, sender: t.sender.track?.id, receiver: t.receiver.track.id, kind: t.receiver.track.kind, muted: t.receiver.track.muted })),
        stats: [...(await pc.getStats()).values()].filter(s => ['inbound-rtp', 'outbound-rtp'].includes(s.type)).map(s => ({ type: s.type, mid: s.mid, kind: s.kind, frames: s.framesEncoded ?? s.framesDecoded, bytes: s.bytesSent ?? s.bytesReceived }))
      }))) };
    });
    console.log(JSON.stringify(diagnostics));
    await info.attach('room-video-diagnostics', { body: JSON.stringify(diagnostics, null, 2), contentType: 'application/json' });
  }
  await page.evaluate(() => (window as any).roomProbe?.close());
});

test('câmera e tela independentes chegam a três participantes, incluindo entrada tardia e reconexão', async ({ page }) => {
  test.setTimeout(90000);
  await room(page);
  const alice = page.locator('[data-client=alice]'), bob = page.locator('[data-client=bob]'), carol = page.locator('[data-client=carol]');
  await alice.getByRole('button', { name: 'Ligar câmera no canal', exact: true }).click();
  await expect(alice.getByRole('button', { name: 'Desligar câmera do canal', exact: true })).toBeVisible();
  await join(page, 'bob');
  await expect.poll(() => bob.locator('[data-participant-id=alice] video').evaluate((v: HTMLVideoElement) => v.videoWidth), { timeout: 20000 }).toBeGreaterThan(0);
  await alice.getByRole('button', { name: 'Compartilhar tela no canal', exact: true }).click();
  await expect.poll(() => bob.locator('[data-participant-id=alice] video').evaluate((v: HTMLVideoElement) => v.videoHeight)).toBeGreaterThan(0);
  await expect.poll(() => bob.locator('[data-participant-id="alice:camera"] video').evaluate((v: HTMLVideoElement) => v.videoWidth)).toBeGreaterThan(0);
  expect(await bob.locator('[data-participant-id="alice:camera"] audio').evaluate((el: HTMLAudioElement) => el.srcObject)).toBeNull();
  await join(page, 'carol');
  await expect.poll(() => carol.locator('[data-participant-id="alice:camera"] video').evaluate((v: HTMLVideoElement) => v.videoWidth), { timeout: 20000 }).toBeGreaterThan(0);
  await expect.poll(() => carol.locator('[data-participant-id=alice] video').evaluate((v: HTMLVideoElement) => v.videoHeight)).toBeGreaterThan(0);
  expect(await carol.locator('[data-participant-id=alice] video, [data-participant-id="alice:camera"] video').evaluateAll(elements => {
    const tracks = elements.map(el => ((el as HTMLVideoElement).srcObject as MediaStream).getVideoTracks()[0].id);
    return tracks.length === 2 && new Set(tracks).size === 2;
  })).toBe(true);
  await expect(alice.locator('.call-stage-header')).toContainText('Canal de chamada · 3 participantes');
  await alice.screenshot({ path: test.info().outputPath('room-camera.png') });
  await bob.getByRole('button', { name: 'Ligar câmera no canal', exact: true }).click();
  await expect.poll(() => alice.locator('[data-participant-id=bob] video').evaluate((v: HTMLVideoElement) => v.videoWidth)).toBeGreaterThan(0);
  // Rebuild one real peer pair while retaining the local camera and screen capture.
  await page.evaluate(() => {
    const probe = (window as any).roomProbe;
    probe.cameraTrack = probe.controllers.alice.cameraPreview.getVideoTracks()[0]; probe.beforeRestart = probe.restarts;
    const peer = probe.peers.find((p: RTCPeerConnection) => p.connectionState === 'connected');
    Object.defineProperty(peer, 'connectionState', { configurable: true, value: 'failed' });
    peer.dispatchEvent(new Event('connectionstatechange')); delete peer.connectionState;
  });
  await expect.poll(() => page.evaluate(() => { const p = (window as any).roomProbe; return p.restarts > p.beforeRestart; }), { timeout: 15000 }).toBe(true);
  await expect.poll(() => page.evaluate(() => {
    const probe = (window as any).roomProbe;
    return probe.controllers.bob.remote.some((p: any) => p.email === 'alice' && p.sharing && p.cameraEnabled) &&
      probe.peers.filter((p: RTCPeerConnection) => p.signalingState !== 'closed').every((p: RTCPeerConnection) => p.connectionState === 'connected');
  }), { timeout: 20000 }).toBe(true);
  await alice.getByRole('button', { name: 'Parar transmissão do canal', exact: true }).click();
  await expect(bob.locator('[data-participant-id="alice:camera"]')).toHaveCount(0);
  await expect.poll(() => bob.locator('[data-participant-id=alice] video').evaluate((v: HTMLVideoElement) => v.videoWidth)).toBeGreaterThan(0);
  await alice.getByRole('button', { name: 'Compartilhar tela no canal', exact: true }).click();
  await alice.getByRole('button', { name: 'Desligar câmera do canal', exact: true }).click();
  await expect.poll(() => page.evaluate(() => (window as any).roomProbe.cameraTrack.readyState)).toBe('ended');
  await expect.poll(() => page.evaluate(() => (window as any).roomProbe.controllers.bob.remote.find((p: any) => p.email === 'alice')?.cameraEnabled)).toBe(false);
  await expect.poll(() => bob.locator('[data-participant-id=alice] video').evaluate((v: HTMLVideoElement) => v.videoHeight)).toBeGreaterThan(0);
  await page.evaluate(() => { const p = (window as any).roomProbe; p.exitTracks = [...p.controllers.alice.microphoneStream.getTracks(), ...p.screens.at(-1).getTracks()]; });
  await alice.getByRole('button', { name: 'Sair do canal de chamada', exact: true }).click();
  await expect.poll(() => page.evaluate(() => (window as any).roomProbe.exitTracks.every((t: MediaStreamTrack) => t.readyState === 'ended'))).toBe(true);
  expect(await page.evaluate(() => (window as any).roomProbe.errors)).toEqual([]);
});

test('Push to Talk sincroniza o silêncio e soltar a tecla ou perder foco fecha o microfone', async ({ page }) => {
  await room(page); await join(page, 'bob');
  const alice = page.locator('[data-client=alice]'), bob = page.locator('[data-client=bob]');
  await alice.getByRole('button', { name: 'Silenciar microfone do canal', exact: true }).click();
  await expect(bob.locator('[data-participant-id=alice] .participant-status')).toContainText('Microfone silenciado', { timeout: 5000 });
  await page.evaluate(async () => {
    const path = '/src/controllers/usePushToTalk.ts';
    const { savePtt } = await import(path);
    savePtt({ enabled: true, binding: { code: 'KeyV', label: 'V', ctrl: false, alt: false, shift: false } });
    (document.activeElement as HTMLElement)?.blur();
  });
  await expect(alice.getByRole('button', { name: 'Segure V para falar', exact: true })).toBeDisabled();
  const enabled = () => page.evaluate(() => (window as any).roomProbe.controllers.alice.microphoneStream.getAudioTracks()[0].enabled);
  expect(await enabled()).toBe(false);
  await page.keyboard.down('v');
  await expect.poll(enabled).toBe(true);
  await expect(alice.locator('[data-participant-id=alice] .is-muted')).toHaveCount(0);
  await expect(bob.locator('[data-participant-id=alice] .is-muted')).toHaveCount(0, { timeout: 1000 });
  await page.keyboard.up('v');
  await expect.poll(enabled).toBe(false);
  await page.keyboard.down('v');
  await expect.poll(enabled).toBe(true);
  await page.evaluate(() => window.dispatchEvent(new Event('blur')));
  await expect.poll(enabled).toBe(false);
  await page.keyboard.up('v');
  expect(await page.evaluate(() => (window as any).roomProbe.errors)).toEqual([]);
});

test('permissão negada e troca de dispositivo preservam a voz e a câmera anterior', async ({ page }) => {
  await room(page); await join(page, 'bob');
  const alice = page.locator('[data-client=alice]');
  await page.evaluate(() => {
    const probe = (window as any).roomProbe;
    navigator.mediaDevices.getUserMedia = async options => {
      if (options?.video) throw new DOMException('denied', 'NotAllowedError');
      return probe.capture(options);
    };
  });
  await alice.getByRole('button', { name: 'Ligar câmera no canal', exact: true }).click();
  await expect.poll(() => page.evaluate(() => (window as any).roomProbe.errors)).toEqual(['Permita o acesso à câmera para ativar o vídeo no canal.']);
  expect(await page.evaluate(() => (window as any).roomProbe.controllers.alice.microphoneStream.getAudioTracks()[0].readyState)).toBe('live');
  await page.evaluate(() => {
    const probe = (window as any).roomProbe;
    navigator.mediaDevices.enumerateDevices = async () => ['first', 'second'].map(deviceId => ({ deviceId, kind: 'videoinput', label: deviceId })) as MediaDeviceInfo[];
    navigator.mediaDevices.getUserMedia = async options => {
      if (!options?.video) return probe.capture(options);
      const deviceId = (options.video as MediaTrackConstraints).deviceId as { exact?: string };
      const stream = await probe.capture({ video: true, audio: false });
      Object.defineProperty(stream.getVideoTracks()[0], 'getSettings', { value: () => ({ deviceId: deviceId?.exact ?? 'first' }) });
      return stream;
    };
  });
  await alice.getByRole('button', { name: 'Ligar câmera no canal', exact: true }).click();
  await expect(alice.getByRole('button', { name: 'Desligar câmera do canal', exact: true })).toBeVisible();
  await page.evaluate(() => { const p = (window as any).roomProbe; p.previousCamera = p.controllers.alice.cameraPreview.getVideoTracks()[0]; });
  await alice.getByLabel('Câmera do canal', { exact: true }).selectOption('second');
  await expect.poll(() => page.evaluate(() => (window as any).roomProbe.controllers.alice.cameraDeviceId)).toBe('second');
  expect(await page.evaluate(() => (window as any).roomProbe.previousCamera.readyState)).toBe('ended');
  await page.evaluate(() => {
    const p = (window as any).roomProbe; p.previousCamera = p.controllers.alice.cameraPreview.getVideoTracks()[0];
    navigator.mediaDevices.getUserMedia = async () => { throw new DOMException('busy', 'NotReadableError'); };
  });
  await alice.getByLabel('Câmera do canal', { exact: true }).selectOption('first');
  await expect.poll(() => page.evaluate(() => (window as any).roomProbe.errors.length)).toBe(2);
  expect(await page.evaluate(() => (window as any).roomProbe.previousCamera.readyState)).toBe('live');
  await page.evaluate(() => { const t = (window as any).roomProbe.previousCamera; t.stop(); t.dispatchEvent(new Event('ended')); });
  await expect(alice.getByRole('button', { name: 'Ligar câmera no canal', exact: true })).toBeVisible();
});

test('sair e voltar enquanto a permissão está pendente descarta a captura antiga', async ({ page }) => {
  await room(page);
  await page.evaluate(() => {
    const probe = (window as any).roomProbe;
    const permission = new Promise<void>(resolve => probe.release = resolve);
    navigator.mediaDevices.getUserMedia = async options => {
      if (!options?.video) return probe.capture(options);
      probe.requested = true; await permission;
      const stream = await probe.capture(options); probe.lateTrack = stream.getVideoTracks()[0]; return stream;
    };
  });
  const alice = page.locator('[data-client=alice]');
  await alice.getByRole('button', { name: 'Ligar câmera no canal', exact: true }).click();
  await expect.poll(() => page.evaluate(() => (window as any).roomProbe.requested)).toBe(true);
  await alice.getByRole('button', { name: 'Sair do canal de chamada', exact: true }).click();
  await page.evaluate(() => (window as any).roomProbe.controllers.alice.join(51));
  await page.evaluate(() => (window as any).roomProbe.release());
  await expect.poll(() => page.evaluate(() => (window as any).roomProbe.lateTrack?.readyState)).toBe('ended');
  await expect(alice.getByRole('button', { name: 'Ligar câmera no canal', exact: true })).toBeEnabled();
  expect(await page.evaluate(() => (window as any).roomProbe.controllers.alice.cameraEnabled)).toBe(false);
});

test('cliente sem suporte a vídeo duplo mantém câmera ou tela pelo vídeo principal', async ({ page }) => {
  await room(page, true); await join(page, 'bob');
  expect(await page.evaluate(() => (window as any).roomProbe.peers.every((p: RTCPeerConnection) => p.getTransceivers().filter(t => t.receiver.track.kind === 'video').length === 1))).toBe(true);
  const alice = page.locator('[data-client=alice]'), bob = page.locator('[data-client=bob]');
  await alice.getByRole('button', { name: 'Ligar câmera no canal', exact: true }).click();
  await expect.poll(() => bob.locator('[data-participant-id=alice] video').evaluate((v: HTMLVideoElement) => v.videoWidth)).toBeGreaterThan(0);
  await expect(bob.locator('[data-participant-id="alice:camera"]')).toHaveCount(0);
  await alice.getByRole('button', { name: 'Compartilhar tela no canal', exact: true }).click();
  await expect(alice.getByRole('status').filter({ hasText: 'recebem apenas a tela' })).toBeVisible();
  await expect.poll(() => page.evaluate(() => { const p = (window as any).roomProbe; const remote = p.controllers.bob.remote.find((r: any) => r.email === 'alice');
    return remote?.sharing && !remote.cameraEnabled && p.peers.some((pc: RTCPeerConnection) => pc.getSenders().some(s => s.track === p.screens.at(-1).getVideoTracks()[0]));
  })).toBe(true);
  await expect.poll(() => bob.locator('[data-participant-id=alice] video').evaluate((v: HTMLVideoElement) => v.videoHeight)).toBeGreaterThan(0);
  await alice.getByRole('button', { name: 'Parar transmissão do canal', exact: true }).click();
  await expect.poll(() => page.evaluate(() => { const r = (window as any).roomProbe.controllers.bob.remote.find((r: any) => r.email === 'alice'); return r?.cameraEnabled && !r.sharing; })).toBe(true);
  await expect.poll(() => bob.locator('[data-participant-id=alice] video').evaluate((v: HTMLVideoElement) => v.videoWidth)).toBeGreaterThan(0);
  expect(await page.evaluate(() => (window as any).roomProbe.errors)).toEqual([]);
});
