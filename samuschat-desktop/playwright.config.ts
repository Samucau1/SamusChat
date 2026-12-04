import { defineConfig } from '@playwright/test';
const localTurnTls = process.env.TURN_TEST_SELF_SIGNED_LOCAL === '1';
if (localTurnTls && !(process.env.TURN_TEST_URLS ?? '').split(',').every(url => /^turns?:127\.0\.0\.1:/.test(url))) throw Error('Self-signed test mode is restricted to localhost TURN');
const webPort = Number(process.env.SAMUSCHAT_TEST_WEB_PORT || 5174);
if (!Number.isInteger(webPort) || webPort < 1024 || webPort > 65535) throw Error('Invalid local test port');
export default defineConfig({
  testDir: './tests', workers: 1, timeout: 60000,
  use: { channel: 'msedge', baseURL: `http://127.0.0.1:${webPort}`, viewport: { width: 1440, height: 900 }, permissions: ['microphone'], trace: 'retain-on-failure',
    launchOptions: { args: ['--use-fake-ui-for-media-stream', '--use-fake-device-for-media-stream', '--autoplay-policy=no-user-gesture-required', ...(localTurnTls ? ['--ignore-certificate-errors'] : [])] } },
  webServer: { command: `npm run dev -- --port ${webPort} --strictPort`, url: `http://127.0.0.1:${webPort}`, reuseExistingServer: false,
    env: { SAMUSCHAT_API_URL: process.env.SAMUSCHAT_TEST_API_URL || 'http://127.0.0.1:18082',
      VITE_FIREBASE_API_KEY: '', VITE_FIREBASE_PROJECT_ID: '', VITE_FIREBASE_MESSAGING_SENDER_ID: '', VITE_FIREBASE_APP_ID: '', VITE_FIREBASE_VAPID_KEY: '' } },
});
