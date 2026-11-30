import { test, expect } from '@playwright/test';

test('abre foto e vídeo no chat e baixa apenas pelo ícone', async ({ page }) => {
  const downloads: string[] = [];
  page.on('download', item => downloads.push(item.suggestedFilename()));
  await page.goto('/');
  await page.evaluate(async () => {
    const modulePath = '/src/views/SecureAttachment.tsx';
    const reactPath = '/node_modules/.vite/deps/react.js';
    const domPath = '/node_modules/.vite/deps/react-dom_client.js';
    const { SecureAttachment } = await import(modulePath);
    const react = await import(reactPath), dom = await import(domPath);
    const { createElement } = react.default ?? react, { createRoot } = dom.default ?? dom;
    const canvas = document.createElement('canvas'); canvas.width = 80; canvas.height = 60;
    const ctx = canvas.getContext('2d')!; ctx.fillRect(0, 0, 80, 60);
    const photo = await new Promise<Blob>(resolve => canvas.toBlob(blob => resolve(blob!)));
    const stream = canvas.captureStream(10);
    const recorder = new MediaRecorder(stream, { mimeType: 'video/webm;codecs=vp8' });
    const chunks: Blob[] = [];
    recorder.ondataavailable = e => chunks.push(e.data);
    const video = new Promise<Blob>(resolve => { recorder.onstop = () => resolve(new Blob(chunks, { type: 'video/webm' })); });
    recorder.start();
    for (let i = 0; i < 12; i++) {
      ctx.fillStyle = i % 2 ? 'red' : 'blue'; ctx.fillRect(0, 0, 80, 60);
      await new Promise(resolve => setTimeout(resolve, 100));
    }
    await new Promise(resolve => setTimeout(resolve, 300)); recorder.stop();
    const clip = await video; if (clip.size < 100) throw Error("Missing video fixture"); stream.getTracks().forEach(t => t.stop());
    const container = document.createElement('main'); document.body.replaceChildren(container);
    createRoot(container).render([['foto.png', photo], ['filme.webm', clip]].map(([name, blob]) =>
      createElement(SecureAttachment, { key: name, href: '/uploads/' + name, name, image: name === 'foto.png', load: async () => blob })));
  });
  await page.getByRole('button', { name: 'Ampliar foto' }).click();
  await expect(page.getByRole('dialog').getByAltText('Imagem ampliada')).toBeVisible();
  await page.keyboard.press('Escape');
  const thumbnail = page.getByRole('button', { name: 'Assistir vídeo' });
  await expect.poll(() => thumbnail.locator('video').evaluate((v: HTMLVideoElement) => v.readyState)).toBeGreaterThanOrEqual(2);
  await thumbnail.click();
  await expect.poll(() => page.locator('dialog video').evaluate((v: HTMLVideoElement) => v.videoWidth)).toBe(80);
  await expect.poll(() => page.locator('dialog video').evaluate((v: HTMLVideoElement) => v.currentTime)).toBeGreaterThan(0);
  expect(downloads).toEqual([]);
  const saved = page.waitForEvent('download');
  await page.getByRole('dialog').getByRole('link', { name: 'Baixar arquivo' }).click();
  expect((await saved).suggestedFilename()).toBe('filme.webm');
});
