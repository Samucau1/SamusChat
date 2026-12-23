import { test, expect } from '@playwright/test';

test('observador recebe entrada, estado de mídia e saída por WebSocket e recupera após reconectar', async ({ page, request }) => {
  expect(['localhost', '127.0.0.1']).toContain(new URL(process.env.SAMUSCHAT_TEST_API_URL ?? 'http://127.0.0.1:18082').hostname);
  const stamp = crypto.randomUUID().slice(0, 8), password = 'VoiceRealtimeTest42!';
  const accounts = [];
  for (const role of ['observer', 'speaker']) {
    const email = `${role}_${stamp}@example.test`, username = `${role}_${stamp}`;
    const response = await request.post('/api/auth/register', { data: { email, username, password } });
    expect(response.ok()).toBe(true);
    accounts.push({ email, username, token: (await response.json()).data.token });
  }
  const owner = { Authorization: `Bearer ${accounts[0].token}` }, speaker = { Authorization: `Bearer ${accounts[1].token}` };
  const created = await request.post('/api/servers', { headers: owner, data: { name: `Realtime ${stamp}` } });
  expect(created.ok()).toBe(true);
  const server = (await created.json()).data;
  expect((await request.post('/api/servers/join', { headers: speaker, data: { code: server.inviteCode } })).ok()).toBe(true);
  const channelResponse = await request.post(`/api/servers/${server.id}/channels`, { headers: owner, data: { name: 'Sala ao vivo', type: 'VOICE' } });
  expect(channelResponse.ok()).toBe(true);
  const channel = (await channelResponse.json()).data;
  let subscribed = 0, invalidations = 0;
  const sockets: import('@playwright/test').WebSocket[] = [];
  page.on('websocket', socket => {
    sockets.push(socket);
    socket.on('framesent', event => { if (String(event.payload).includes(`destination:/topic/server/${server.id}/voice-presence`)) subscribed++; });
    socket.on('framereceived', event => { if (String(event.payload).includes(`destination:/topic/server/${server.id}/voice-presence`)) invalidations++; });
  });
  await page.goto('/');
  await page.getByLabel('Email', { exact: true }).fill(accounts[0].email);
  await page.getByLabel('Senha', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Entrar', exact: true }).click();
  await page.getByRole('button', { name: server.name, exact: true }).click();
  await expect.poll(() => subscribed).toBe(1);
  const group = page.getByRole('group', { name: 'Participantes em Sala ao vivo', exact: true });
  try {
    expect((await request.post(`/api/channels/${channel.id}/call/join`, { headers: speaker })).ok()).toBe(true);
    await expect(group.getByRole('button')).toHaveCount(1, { timeout: 4000 });
    await expect.poll(() => invalidations).toBeGreaterThan(0);
    expect((await request.put(`/api/channels/${channel.id}/call/media`, { headers: speaker, data: { muted: true, cameraEnabled: true, sharing: true } })).ok()).toBe(true);
    await expect(group.locator('.participant-status-item')).toHaveCount(3, { timeout: 4000 });
    expect((await request.get(`/api/channels/${channel.id}/call`, { headers: owner })).status()).toBe(401);

    // Force transport loss; reconnect must subscribe again and reload the snapshot.
    const before = subscribed;
    await page.evaluate(() => window.dispatchEvent(new Event('offline')));
    expect((await request.post(`/api/channels/${channel.id}/call/leave`, { headers: speaker })).ok()).toBe(true);
    await page.evaluate(() => window.dispatchEvent(new Event('online')));
    await expect.poll(() => subscribed, { timeout: 15000 }).toBeGreaterThan(before);
    await expect(group).toHaveCount(0);
    expect((await request.post(`/api/channels/${channel.id}/call/join`, { headers: speaker })).ok()).toBe(true);
    await expect(group.getByRole('button')).toHaveCount(1, { timeout: 4000 });
    await group.getByRole('button').click();
    await expect(page.getByRole('dialog', { name: 'Perfil do usuário' })).toContainText(accounts[1].username);
    await page.keyboard.press('Escape');
    await page.screenshot({ path: '../logs/ui-voice-realtime.png' });
  } finally {
    await request.post(`/api/channels/${channel.id}/call/leave`, { headers: speaker });
  }
});
