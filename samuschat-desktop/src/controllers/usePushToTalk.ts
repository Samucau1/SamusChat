import { useEffect, useState, type RefObject } from 'react';

const storageKey = 'samuschat.pushToTalk.v1';
const changed = 'samuschat:push-to-talk';
type Binding = { code: string; label: string; ctrl: boolean; alt: boolean; shift: boolean };
type Preference = { enabled: boolean; binding: Binding };
const initial: Preference = { enabled: false, binding: { code: 'KeyV', label: 'V', ctrl: false, alt: false, shift: false } };

function read(): Preference {
  try {
    const p = JSON.parse(localStorage.getItem(storageKey) || 'null') as Preference | null;
    if (p && typeof p.enabled === 'boolean' && typeof p.binding?.code === 'string' && typeof p.binding.label === 'string') return p;
  } catch { /* Storage can be unavailable. */ }
  return initial;
}
let current = read();

export function bindingFor(e: KeyboardEvent): Binding | null {
  if (e.metaKey || !/^(Key[A-Z]|Digit[0-9]|Space|F([1-9]|1[0-2]))$/.test(e.code)) return null;
  const key = e.code === 'Space' ? 'Espaço' : e.code.replace(/^(Key|Digit)/, '');
  const label = [e.ctrlKey && 'Ctrl', e.altKey && 'Alt', e.shiftKey && 'Shift', key].filter(Boolean).join(' + ');
  return { code: e.code, label, ctrl: e.ctrlKey, alt: e.altKey, shift: e.shiftKey };
}
export function savePtt(p: Preference) {
  current = p;
  try { localStorage.setItem(storageKey, JSON.stringify(p)); } catch { /* Still usable for this session. */ }
  window.dispatchEvent(new Event(changed));
}
export function usePttPreference() {
  const [value, setValue] = useState(current);
  useEffect(() => {
    const sync = () => setValue(current);
    const stored = (e: StorageEvent) => { if (e.key === storageKey || e.key === null) { current = read(); window.dispatchEvent(new Event(changed)); } };
    window.addEventListener(changed, sync); window.addEventListener('storage', stored);
    sync();
    return () => { window.removeEventListener(changed, sync); window.removeEventListener('storage', stored); };
  }, []);
  return value;
}
export function pttEnabled() { return current.enabled; }

export function usePushToTalk(microphone: RefObject<MediaStream | null>, stream: MediaStream | null, setMuted: (value: boolean) => void) {
  const preference = usePttPreference();
  useEffect(() => {
    if (!stream || !preference.enabled) return;
    let held = false;
    const gate = (talk: boolean) => {
      held = talk;
      const track = microphone.current?.getAudioTracks()[0];
      if (track) { track.enabled = talk; setMuted(!talk); }
    };
    const release = () => gate(false);
    const blocked = () => document.hidden || !!document.querySelector('dialog[open]') ||
      !!document.activeElement?.closest('input,textarea,select,[contenteditable="true"],[role="textbox"]');
    const { binding } = preference;
    function down(e: KeyboardEvent) {
      if (blocked() || e.isComposing || e.metaKey || e.ctrlKey !== binding.ctrl || e.altKey !== binding.alt || e.shiftKey !== binding.shift) {
        if (held) release();
        return;
      }
      if (e.code !== binding.code || (e.code === 'Space' && document.activeElement?.closest('button,a'))) return;
      e.preventDefault();
      if (!e.repeat) gate(true);
    }
    function up(e: KeyboardEvent) {
      if (held && (e.code === binding.code || e.ctrlKey !== binding.ctrl || e.shiftKey !== binding.shift || e.altKey !== binding.alt)) release();
    }
    const focus = () => { if (held && blocked()) release(); };
    release();
    window.addEventListener('keydown', down); window.addEventListener('keyup', up);
    window.addEventListener('blur', release); window.addEventListener('pagehide', release);
    document.addEventListener('visibilitychange', release); document.addEventListener('focusin', focus);
    return () => {
      release();
      window.removeEventListener('keydown', down); window.removeEventListener('keyup', up);
      window.removeEventListener('blur', release); window.removeEventListener('pagehide', release);
      document.removeEventListener('visibilitychange', release); document.removeEventListener('focusin', focus);
    };
  }, [microphone, stream, preference, setMuted]);
  return preference.enabled ? preference.binding.label : '';
}
