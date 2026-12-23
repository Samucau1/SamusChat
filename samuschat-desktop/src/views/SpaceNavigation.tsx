import { useState } from 'react';

export type Space = 'PERSONAL' | 'COMMUNITY' | 'WORK';
const spaces: { id: Space; label: string; path: string }[] = [
  { id: 'PERSONAL', label: 'Pessoal', path: 'M21 11.5a8.5 8.5 0 0 1-8.5 8.5H5l-3 2v-7.5A8.5 8.5 0 1 1 21 11.5Z' },
  { id: 'COMMUNITY', label: 'Comunidades', path: 'M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75M13 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0' },
  { id: 'WORK', label: 'Workplace', path: 'M5 7h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2ZM8 7V5a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2M3 12a22 22 0 0 0 18 0M12 12v3' },
];

export function SpaceNavigation({ account, selected, workplace, change }: { account: string; selected: Space; workplace: boolean; change(space: Space): void }) {
  const key = `samuschat.spaces.collapsed:${account}`;
  const [collapsed, setCollapsed] = useState(() => { try { return localStorage.getItem(key) === 'true'; } catch { return false; } });
  function toggle() {
    const next = !collapsed;
    setCollapsed(next);
    try { localStorage.setItem(key, String(next)); } catch { /* The control still works without persistent storage. */ }
  }
  return <section className="space-switcher" aria-label="Seletor de espaços">
    <button type="button" className="space-toggle" aria-expanded={!collapsed} aria-controls="space-options" aria-label={collapsed ? 'Mostrar espaços' : 'Recolher espaços'} onClick={toggle}>
      <span>{collapsed ? spaces.find(item => item.id === selected)?.label : 'Espaços'}</span>
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true" style={{ transform: collapsed ? undefined : 'rotate(180deg)' }}><path d="m6 9 6 6 6-6" /></svg>
    </button>
    <nav id="space-options" className="space-tabs" aria-label="Espaços" hidden={collapsed}>
      {spaces.filter(item => item.id !== 'WORK' || workplace).map(item => <button type="button" key={item.id} aria-pressed={selected === item.id} onClick={() => change(item.id)}>
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d={item.path} /></svg><span>{item.label}</span>
      </button>)}
    </nav>
  </section>;
}
