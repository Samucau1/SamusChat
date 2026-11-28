import { test, expect } from '@playwright/test';
import { constrainScreen, constrainSender, screenCaptureOptions, screenProfile, lowerScreenProfile, screenMetrics, screenUnderPressure, encoderSample } from '../src/models/screenShare';

for (const mode of ['protected', 'applied', 'unsupported', 'ignored', 'rejected', 'mixed', 'video-only'] as const) {
  test(`captura exclui o próprio áudio antes do envio: ${mode}`, async ({ page }) => {
    await page.goto('/');
    const result = await page.evaluate(async mode => {
      const { captureScreen, screenProfile, screenAudioWarning } = await import('/src/models/screenShare.ts');
      const { DeviceAudioTransport } = await import('/src/models/deviceAudio.ts');
      const context = new AudioContext();
      const source = context.createOscillator(), destination = context.createMediaStreamDestination();
      source.connect(destination); source.start();
      // Separate microphone must remain live when unsafe system audio is stopped.
      const microphone = context.createMediaStreamDestination().stream.getAudioTracks()[0];
      const canvas = document.createElement('canvas');
      const video = canvas.captureStream(30).getVideoTracks()[0];
      const audio = destination.stream.getAudioTracks()[0];
      const tracks = mode === 'video-only' ? [] : [audio];
      if (mode === 'mixed') tracks.push(audio.clone());
      let applied = 0;
      for (const [index, track] of tracks.entries()) {
        let restricted = mode === 'protected' || mode === 'mixed' && index === 0;
        Object.defineProperty(track, 'getSettings', { value: () => ({ restrictOwnAudio: restricted }) });
        Object.defineProperty(track, 'applyConstraints', { value: async (constraints: any) => {
          if (constraints.restrictOwnAudio?.exact !== true) throw new Error('Exclusion must be mandatory');
          applied++;
          if (mode === 'rejected') throw new DOMException('Unsupported', 'OverconstrainedError');
          if (mode === 'applied') restricted = true;
        } });
      }
      const original = new MediaStream([video, ...tracks]);
      let pickerCalled = false, ownAudioRequested = false, systemAudioRequested = false;
      Object.defineProperty(navigator.mediaDevices, 'getSupportedConstraints', { value: () => ({ restrictOwnAudio: mode !== 'unsupported' }) });
      Object.defineProperty(navigator.mediaDevices, 'getDisplayMedia', { value: (options: any) => {
        pickerCalled = true;
        ownAudioRequested = options.audio.restrictOwnAudio === true;
        systemAudioRequested = options.systemAudio === 'include' && options.windowAudio === 'system' && options.audio.suppressLocalAudioPlayback === false;
        return Promise.resolve(original);
      } });
      try {
        const pending = captureScreen(screenProfile());
        const pickerInGesture = pickerCalled;
        const stream = await pending;
        const transport = new DeviceAudioTransport(() => {});
        const unsafeAudioCanSend = stream.getAudioTracks().length ? null : await transport.startCapture(stream);
        transport.close();
        return { pickerInGesture, ownAudioRequested, systemAudioRequested, applied,
          audioCount: stream.getAudioTracks().length, audioStates: tracks.map(track => track.readyState),
          videoState: video.readyState, microphoneState: microphone.readyState,
          warning: screenAudioWarning(stream), unsafeAudioCanSend };
      } finally {
        [video, audio, microphone, ...tracks].forEach(track => track.stop());
        source.stop(); await context.close();
      }
    }, mode);
    expect(result.pickerInGesture).toBe(true);
    expect(result.ownAudioRequested).toBe(true);
    expect(result.systemAudioRequested).toBe(true);
    expect(result.videoState).toBe('live');
    expect(result.microphoneState).toBe('live');
    const protectedAudio = mode === 'protected' || mode === 'applied';
    expect(result.audioCount).toBe(protectedAudio ? 1 : 0);
    if (protectedAudio || mode === 'video-only') expect(result.warning).toBeUndefined();
    else {
      expect(result.warning).toContain('exclusão do som do SamusChat');
      expect(result.audioStates.every(state => state === 'ended')).toBe(true);
      expect(result.unsafeAudioCanSend).toBe(false);
    }
    if (mode === 'protected' || mode === 'unsupported' || mode === 'video-only') expect(result.applied).toBe(0);
    else expect(result.applied).toBe(1);
  });
}

test('PC solicita 900p, exige captura a 30 fps e mantém bitrate por conexão', async () => {
  let constraints: MediaTrackConstraints | undefined;
  let applied: RTCRtpSendParameters | undefined;
  const track = { contentHint: '', applyConstraints: async (value: MediaTrackConstraints) => { constraints = value; }, getSettings: () => ({ width: 1600, height: 900, frameRate: 30 }) } as unknown as MediaStreamTrack;
  const sender = { track, getParameters: () => ({ encodings: [{}], transactionId: 'transaction' }), setParameters: async (value: RTCRtpSendParameters) => { applied = value; } } as unknown as RTCRtpSender;
  const options = screenCaptureOptions() as DisplayMediaStreamOptions & { windowAudio: string; selfBrowserSurface: string };
  expect(options.video).toEqual({ width: { ideal: 1600 }, height: { ideal: 900 }, frameRate: { ideal: 30 } });
  expect(options.audio).toMatchObject({ restrictOwnAudio: true, echoCancellation: false, noiseSuppression: false, autoGainControl: false, suppressLocalAudioPlayback: false });
  expect(options.systemAudio).toBe('include');
  expect(options.windowAudio).toBe('system');
  expect(options.selfBrowserSurface).toBe('include');
  await constrainScreen(track); await constrainSender(sender);
  expect(track.contentHint).toBe('motion');
  expect(constraints).toEqual({ height: { exact: 900 }, frameRate: { exact: 30 } });
  expect(applied?.encodings[0]).toMatchObject({ maxBitrate: 4000000, maxFramerate: 30, scaleResolutionDownBy: 1 });
  expect(applied?.degradationPreference).toBe('maintain-framerate');
  expect(applied?.transactionId).toBe('transaction');
});

test('qualidades manuais e redução automática respeitam piso e não ampliam a escolha', () => {
  for (const [height, fps] of [[720, 30], [900, 15], [100, 60], [2160, 999]]) expect(() => screenProfile(height, fps)).toThrow('750p');
  let current = screenProfile(2160, 60);
  const sequence: string[] = [];
  while (true) {
    sequence.push(`${current.height}/${current.frameRate}`);
    expect(current.height).toBeGreaterThanOrEqual(750); expect(current.frameRate).toBeGreaterThanOrEqual(30);
    const next = lowerScreenProfile(current); if (!next) break; current = next;
  }
  expect(sequence).toEqual(['2160/60', '2160/30', '1440/30', '1080/30', '900/30', '750/30']);
  expect(lowerScreenProfile(screenProfile(750, 30))).toBeNull();
});

test('feedback mede somente codificação e não confunde tela estática com sobrecarga', () => {
  const metrics = screenMetrics({ timestamp: 3000, frames: 160, bytes: 210000, encodeSeconds: 1.8, height: 1080, reason: 'cpu', powerEfficient: false },
    { timestamp: 1000, frames: 100, bytes: 10000, encodeSeconds: 1 });
  expect(metrics.fps).toBe(30); expect(metrics.bitrate).toBe(800000);
  expect(metrics.encodeMs).toBeCloseTo(13.333, 2); expect(metrics.powerEfficient).toBe(false);
  expect(screenUnderPressure(metrics, screenProfile(1080, 60))).toBe(true);
  expect(screenUnderPressure({ reason: 'none', fps: 0 }, screenProfile(750))).toBe(false);
  expect(screenUnderPressure({ reason: 'bandwidth' }, screenProfile())).toBe(true);
  expect(screenMetrics({ timestamp: 500, frames: 1, bytes: 2, encodeSeconds: 0.01 }, { timestamp: 1000, frames: 40, bytes: 100, encodeSeconds: 1 }).encodeMs).toBeUndefined();
  const report = new Map([['video', { type: 'outbound-rtp', kind: 'video', timestamp: 3000, framesEncoded: 160, qualityLimitationReason: 'cpu' }], ['audio', { type: 'outbound-rtp', kind: 'audio', timestamp: 3000 }]]) as unknown as RTCStatsReport;
  expect(encoderSample(report)?.frames).toBe(160);
});

test('PC rejeita captura abaixo de 750p ou configurada abaixo de 30 fps', async () => {
  for (const settings of [{ height: 720, frameRate: 30 }, { height: 900, frameRate: 15 }, {}]) {
    const track = { applyConstraints: async () => {}, getSettings: () => settings } as unknown as MediaStreamTrack;
    await expect(constrainScreen(track)).rejects.toThrow('750p');
  }
});

test('codificador sem a preferência nova mantém limites ao usar alternativa compatível', async () => {
  const attempts: RTCRtpSendParameters[] = [];
  const sender = {
    getParameters: () => ({ encodings: [{}], transactionId: `transaction-${attempts.length}` }),
    setParameters: async (value: RTCRtpSendParameters) => {
      attempts.push(value);
      if ((value.degradationPreference as string) === 'maintain-framerate') throw new DOMException('Not supported', 'NotSupportedError');
    },
  } as unknown as RTCRtpSender;
  await constrainSender(sender, screenProfile(750, 30));
  expect(attempts.map(item => item.degradationPreference)).toEqual(['maintain-framerate', 'balanced']);
  expect(attempts[1].transactionId).toBe('transaction-1');
  for (const item of attempts) expect(item.encodings[0]).toMatchObject({ maxBitrate: 2500000, maxFramerate: 30, scaleResolutionDownBy: 1 });
});

test('navegador sem preferências opcionais conserva limites e erros de conexão continuam visíveis', async () => {
  const attempts: RTCRtpSendParameters[] = [];
  const sender = { getParameters: () => ({ encodings: [{}] }), setParameters: async (value: RTCRtpSendParameters) => {
    attempts.push(value); if (value.degradationPreference) throw new TypeError('Unsupported enum');
  } } as unknown as RTCRtpSender;
  await constrainSender(sender);
  expect(attempts).toHaveLength(3);
  expect(attempts[2]).not.toHaveProperty('degradationPreference');
  expect(attempts[2].encodings[0].maxFramerate).toBe(30);
  let calls = 0;
  const closed = { getParameters: () => ({ encodings: [{}] }), setParameters: async () => { calls++; throw new DOMException('Connection closed', 'InvalidStateError'); } } as unknown as RTCRtpSender;
  await expect(constrainSender(closed)).rejects.toThrow('Connection closed');
  expect(calls).toBe(1);
});
