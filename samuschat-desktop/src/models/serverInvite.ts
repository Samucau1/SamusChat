const tokenPattern = /^[A-Za-z0-9_-]{43}$/;

export function inviteToken(value: string): string | null {
  try {
    const url = new URL(value.trim(), window.location.origin);
    if (url.origin !== window.location.origin || url.pathname !== '/') return null;
    const token = new URLSearchParams(url.hash.slice(1)).get('invite');
    return token && tokenPattern.test(token) ? token : null;
  } catch { return null; }
}
export function inviteUrl(token: string): string {
  if (!tokenPattern.test(token)) throw new Error('Convite inválido.');
  return `${window.location.origin}/#invite=${token}`;
}
export function clearInviteLocation() {
  const url = new URL(window.location.href);
  if (!new URLSearchParams(url.hash.slice(1)).has('invite')) return;
  url.hash = ''; window.history.replaceState(window.history.state, '', url);
}
export function messageInvite(content: string | null): string | null {
  for (const candidate of content?.match(/https?:\/\/[^\s<>]+/g) ?? []) {
    const token = inviteToken(candidate);
    if (token) return token;
  }
  return null;
}
