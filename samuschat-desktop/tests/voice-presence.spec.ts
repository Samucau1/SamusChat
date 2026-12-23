import { test, expect } from '@playwright/test';
import type { VoiceParticipant } from '../src/models/apiRepository';

test('salas exibem apenas avatares e o clique abre o perfil sem entrar na chamada', async ({ page }) => {
  const user = { id: 1, publicId: 'usr_preview', username: 'Preview', email: 'private@example.test' };
  let participants: VoiceParticipant[] = [
    { email: 'usr_marina', username: 'Marina', avatarUrl: '/test-avatar.svg' },
    { email: 'usr_lucas', username: 'Lucas' },
  ];
  const calls: string[] = [];
  await page.addInitScript(user => localStorage.setItem('samuschat.desktop.session', JSON.stringify({ token: 'preview-only', refreshToken: 'preview-only', user })), user);
  await page.route('**/test-avatar.svg', route => route.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64"><rect width="64" height="64" fill="#f779bb"/></svg>' }));
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname;
    calls.push(path);
    let data: unknown = [];
    if (path === '/api/users/me') data = user;
    if (path === '/api/servers') data = [
      { id: 1, name: 'Comunidade', channels: [{ id: 10, name: 'Lounge', type: 'VOICE' }, { id: 11, name: 'Vazia', type: 'VOICE' }] },
      { id: 2, name: 'Outro servidor', channels: [{ id: 20, name: 'Outra sala', type: 'VOICE' }] },
    ];
    if (path === '/api/servers/1/voice-presence') data = [{ channelId: 10, participants }, { channelId: 11, participants: [] }];
    if (path === '/api/servers/2/voice-presence') data = [{ channelId: 20, participants: [] }];
    if (path === '/api/friends/profiles/usr_marina') data = { publicId: 'usr_marina', username: 'Marina', bio: 'Perfil da Marina.', relationship: 'NONE' };
    return route.fulfill({ json: { success: true, data } });
  });
  await page.goto('/');
  await page.getByRole('button', { name: 'Comunidade', exact: true }).click();
  const group = page.getByRole('group', { name: 'Participantes em Lounge', exact: true });
  await expect(group.getByRole('button')).toHaveCount(2);
  await expect(group).toHaveText('');
  await expect(group.locator('img')).toHaveCount(1);
  await expect(group.getByRole('button', { name: 'Ver perfil de Lucas' }).locator('svg')).toBeVisible();
  await expect(page.getByRole('group', { name: 'Participantes em Vazia', exact: true })).toHaveCount(0);
  const marina = group.getByRole('button', { name: 'Ver perfil de Marina' });
  await marina.focus();
  await page.keyboard.press('Enter');
  const profile = page.getByRole('dialog', { name: 'Perfil do usuário' });
  await expect(profile).toContainText('Perfil da Marina.');
  await profile.press('Escape');
  await expect(marina).toBeFocused();
  expect(calls.some(path => path.includes('/call/join'))).toBe(false);
  await page.screenshot({ path: '../logs/ui-voice-presence.png' });

  participants[0] = { ...participants[0], muted: true, cameraEnabled: true, sharing: true };
  await page.evaluate(() => window.dispatchEvent(new Event('focus')));
  await expect(marina.locator('.participant-status-item')).toHaveCount(3);
  await marina.hover();
  await expect(marina.getByText('Microfone silenciado', { exact: true })).toBeVisible();
  await expect(marina.getByText('Câmera ligada', { exact: true })).toBeVisible();
  await expect(marina.getByText('Transmitindo tela', { exact: true })).toBeVisible();
  await expect(group).not.toContainText('Marina');
  for (const theme of ['pink-eclipse', 'midnight', 'absolute-black', 'ultraviolet']) {
    await page.evaluate(theme => document.documentElement.dataset.theme = theme, theme);
    expect(await marina.evaluate(element => getComputedStyle(element).backgroundImage)).toContain('linear-gradient');
  }
  await page.screenshot({ path: '../logs/ui-voice-presence-status.png' });

  // Presence refresh removes departed people without joining the room.
  participants = participants.filter(person => person.email !== 'usr_marina');
  await page.evaluate(() => window.dispatchEvent(new Event('focus')));
  await expect(group.getByRole('button')).toHaveCount(1);
  await page.getByRole('button', { name: 'Outro servidor', exact: true }).click();
  await expect(page.locator('.voice-channel-avatar')).toHaveCount(0);
  await page.getByRole('button', { name: 'Comunidade', exact: true }).click();
  await expect(group.getByRole('button')).toHaveCount(1);

  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('button', { name: 'Abrir conversas e servidores' }).click();
  const bounds = await group.getByRole('button').boundingBox();
  expect(bounds!.width).toBeGreaterThanOrEqual(44);
  expect(bounds!.height).toBeGreaterThanOrEqual(44);
  expect(bounds!.x + bounds!.width).toBeLessThanOrEqual(390);
  await expect(group).toHaveText('');

  await page.route('**/api/servers/1/voice-presence', route => route.fulfill({ status: 403, json: { success: false, message: 'Acesso negado' } }));
  await page.evaluate(() => window.dispatchEvent(new Event('focus')));
  await expect(page.locator('.voice-channel-avatar')).toHaveCount(0);
  expect(calls.some(path => path.includes('/call/join'))).toBe(false);
});
