import { test, expect, type Page } from '@playwright/test';

const token = 'a'.repeat(43);
const owner = { id: 1, publicId: 'usr_preview', username: 'Preview', email: 'preview@example.test' };
const server = { id: 123, name: 'Comunidade Preview', myRole: 'ADMIN', inviteCode: 'A#%', channels: [{ id: 44, name: 'geral', type: 'TEXT' }] };
const invite = { id: 'invite-1', serverId: 123, serverName: server.name, description: 'Um espaço para aprender juntos.', expiresAt: '2099-12-10T20:00:00Z', maxUses: 25, uses: 0, revoked: false, member: false };
const bot = { id: 'd96f62f4-91b2-4ba0-a568-09228b6b00fe', name: 'Assistente', owner: true, enabled: true, readMessages: true, sendMessages: true };

async function setup(page: Page, authenticated = true) {
  if (authenticated) await page.addInitScript(user => localStorage.setItem('samuschat.desktop.session', JSON.stringify({ token: 'preview-only', refreshToken: 'preview-only', user })), owner);
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname;
    let data: unknown = [];
    if (path === '/api/users/me') data = owner;
    if (path === '/api/servers') data = [server];
    if (path === '/api/friends') data = [{ publicId: 'usr_friend', username: 'Amiga', relationship: 'FRIEND' }, { publicId: 'usr_pending', username: 'Pendente', relationship: 'OUTGOING' }];
    if (path === '/api/server-invites/preview') data = invite;
    if (path === '/api/server-invites/join') data = { ...invite, member: true };
    if (path === '/api/servers/123/invites') data = route.request().method() === 'POST' ? { ...invite, token } : [];
    if (path === '/api/servers/123/bots') data = route.request().method() === 'POST' ? { ...bot, token: 'scb_' + token } : [];
    return route.fulfill({ json: { success: true, data } });
  });
}

test('convite aguarda login e mostra confirmação antes de entrar', async ({ page }) => {
  await setup(page, false);
  await page.goto('/#invite=' + token);
  await expect(page.getByRole('status')).toContainText('Você recebeu um convite');
  await expect(page).toHaveURL(new RegExp('#invite=' + token));
  await page.getByRole('button', { name: 'Criar uma conta', exact: true }).click();
  await expect(page.getByRole('status')).toContainText('Você recebeu um convite');
});

test('aceitar link abre primeiro canal e limpa convite da URL', async ({ page }) => {
  await setup(page); let accepted = false;
  await page.route('**/api/server-invites/join', route => { expect(route.request().postDataJSON()).toEqual({ token }); accepted = true; return route.fulfill({ json: { success: true, data: { ...invite, member: true } } }); });
  await page.goto('/#invite=' + token);
  const dialog = page.getByRole('dialog', { name: 'Convite para servidor' });
  await expect(dialog).toContainText(server.name); expect(accepted).toBe(false);
  await dialog.getByRole('button', { name: 'Aceitar convite', exact: true }).click();
  await expect(dialog).toHaveCount(0); expect(accepted).toBe(true);
  await expect(page.locator('.chat-header')).toContainText('geral');
  await expect(page).toHaveURL(/\/$/);
});

test('link expirado informa erro sem entrar nem perder contexto', async ({ page }) => {
  await setup(page); let accepted = false;
  await page.route('**/api/server-invites/preview', route => route.fulfill({ status: 400, json: { success: false, error: 'Convite expirado. Peça um novo link.' } }));
  await page.route('**/api/server-invites/join', route => { accepted = true; return route.abort(); });
  await page.goto('/#invite=' + token);
  const dialog = page.getByRole('dialog'); await expect(dialog.getByRole('alert')).toContainText('Convite expirado');
  await expect(dialog.getByRole('button', { name: 'Aceitar convite', exact: true })).toHaveCount(0);
  await dialog.getByRole('button', { name: 'Agora não', exact: true }).click(); expect(accepted).toBe(false);
});

test('administrador cria link e envia somente ao amigo escolhido', async ({ page }) => {
  await setup(page); const sent: { contact: string | null; content: string }[] = [];
  await page.route('**/api/direct-messages?contact=*', route => { const contact = new URL(route.request().url()).searchParams.get('contact'); sent.push({ contact, content: route.request().postDataJSON().content }); return route.fulfill({ json: { success: true, data: { id: 1 } } }); });
  await page.goto('/'); await page.getByRole('button', { name: server.name, exact: true }).click();
  await page.getByRole('button', { name: 'Configurações do servidor', exact: true }).click();
  await page.getByRole('button', { name: 'Convidar amigos', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Criar link de convite', exact: true }).click();
  await expect(dialog.getByLabel('Link do convite', { exact: true })).toHaveValue(new RegExp('/#invite=' + token));
  await expect(dialog.getByRole('button', { name: 'Convidar Pendente', exact: true })).toHaveCount(0);
  await dialog.getByRole('button', { name: 'Convidar Amiga', exact: true }).click();
  await expect(dialog.getByRole('button', { name: 'Enviado', exact: true })).toBeDisabled();
  expect(sent).toHaveLength(1); expect(sent[0].contact).toBe('usr_friend'); expect(sent[0].content).toContain('/#invite=' + token);
  await page.screenshot({ path: '../logs/server-invites-desktop.png' });
});

test('bot exibe token uma vez e pede confirmação para revogá-lo', async ({ page }) => {
  await setup(page); let options: unknown; let revoked = false;
  await page.route('**/api/servers/123/bots', route => {
    if (route.request().method() === 'POST') { options = route.request().postDataJSON(); return route.fulfill({ json: { success: true, data: { ...bot, token: 'scb_' + token } } }); }
    return route.fulfill({ json: { success: true, data: [] } });
  });
  await page.route('**/api/servers/123/bots/*/token', route => { revoked = true; return route.fulfill({ json: { success: true, data: { ...bot, enabled: false } } }); });
  await page.goto('/'); await page.getByRole('button', { name: server.name, exact: true }).click();
  await page.getByRole('button', { name: 'Configurações do servidor', exact: true }).click();
  await page.getByRole('button', { name: 'Bots e integrações', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Nome do bot', { exact: true }).fill('Assistente');
  await dialog.getByLabel('Ler mensagens e histórico', { exact: true }).check();
  await dialog.getByRole('button', { name: 'Criar bot e gerar token', exact: true }).click();
  expect(options).toEqual({ name: 'Assistente', readMessages: true, sendMessages: true });
  await expect(dialog.getByLabel('Token secreto', { exact: true })).toHaveAttribute('type', 'password');
  await dialog.getByRole('button', { name: 'Ocultar token', exact: true }).click();
  await expect(dialog.getByLabel('Token secreto', { exact: true })).toHaveCount(0);
  await dialog.getByRole('button', { name: 'Revogar token', exact: true }).click(); expect(revoked).toBe(false);
  await dialog.getByRole('button', { name: 'Confirmar alteração', exact: true }).click();
  await expect(dialog).toContainText('Token revogado'); expect(revoked).toBe(true);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.screenshot({ path: '../logs/server-bots-mobile.png' });
  expect(await dialog.evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true);
});

test('colar link rejeita outro domínio e permite abrir convite local', async ({ page }) => {
  await setup(page); await page.goto('/');
  await page.getByRole('button', { name: 'Entrar em servidor', exact: true }).click();
  const input = page.getByLabel('Ou cole um link de convite', { exact: true });
  await input.fill('https://other.example/#invite=' + token);
  await page.getByRole('button', { name: 'Ver convite', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Use um link de convite deste SamusChat');
  await input.fill(new URL('/#invite=' + token, page.url()).href);
  await page.getByRole('button', { name: 'Ver convite', exact: true }).click();
  await expect(page.getByRole('dialog')).toContainText(server.name);
});

test('mensagem recebida abre convite e identifica autor bot sem perfil de pessoa', async ({ page }) => {
  await setup(page);
  await page.route('**/api/channels/44/messages*', route => route.fulfill({ json: { success: true, data: [
    { id: 1, senderEmail: 'usr_friend', senderUsername: 'Amiga', content: `Venha participar!\n${new URL('/#invite=' + token, page.url()).href}`, createdAt: '2026-12-10T20:00:00Z' },
    { id: 2, senderEmail: 'bot_' + bot.id, senderUsername: 'Assistente', senderBot: true, content: 'Pong!', createdAt: '2026-12-10T20:00:01Z' },
  ] } }));
  await page.goto('/'); await page.getByRole('button', { name: server.name, exact: true }).click();
  const botMessage = page.getByRole('article').filter({ hasText: 'Pong!' });
  await expect(botMessage.getByText('BOT', { exact: true })).toBeVisible();
  for (const button of await botMessage.getByRole('button', { name: 'Ver perfil de Assistente', exact: true }).all()) await expect(button).toBeDisabled();
  await page.getByRole('button', { name: 'Ver convite para servidor', exact: true }).click();
  await expect(page.getByRole('dialog', { name: 'Convite para servidor' })).toContainText(server.name);
});
