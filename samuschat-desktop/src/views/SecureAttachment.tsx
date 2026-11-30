import './attachment.css';
import { useEffect, useRef, useState } from 'react';

export function SecureAttachment({ href, image, load, name }: { href: string; image: boolean; load: (url: string) => Promise<Blob | null>; name?: string }) {
  const video = /\.(mp4|webm|3gp)$/i.test(new URL(href, location.origin).pathname);
  const media = image || video || /\.(png|jpe?g|webp|gif)$/i.test(href);
  const holder = useRef<HTMLDivElement>(null), dialog = useRef<HTMLDialogElement>(null);
  const loader = useRef(load); loader.current = load;
  const [src, setSrc] = useState(''), [opened, setOpened] = useState(false);
  const [failed, setFailed] = useState(false), [attempt, retry] = useState(0);
  useEffect(() => {
    if (!media || !holder.current) return;
    let active = true, url = '';
    const observer = new IntersectionObserver(entries => {
      if (!entries.some(entry => entry.isIntersecting)) return;
      observer.disconnect();
      void loader.current(href).then(blob => {
        if (!active) return;
        if (!blob) { setFailed(true); return; }
        url = URL.createObjectURL(blob); setSrc(url);
      }).catch(() => { if (active) setFailed(true); });
    }, { rootMargin: '120px' });
    observer.observe(holder.current);
    return () => { active = false; observer.disconnect(); if (url) URL.revokeObjectURL(url); };
  }, [href, media, attempt]);
  useEffect(() => { if (opened) dialog.current?.showModal(); }, [opened]);
  const filename = name || new URL(href, location.origin).pathname.split('/').pop() || 'anexo';
  async function downloadDocument() {
    const blob = await load(href); if (!blob) return;
    const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = filename;
    a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  }
  if (!media) return <a className="attachment" href={href} onClick={event => { event.preventDefault(); void downloadDocument(); }}>Abrir anexo ↗</a>;
  const label = video ? 'Assistir vídeo' : 'Ampliar foto';
  const save = src && <a className="media-save" href={src} download={filename} aria-label="Baixar arquivo" title="Baixar arquivo">
    <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M12 3v12m-5-5 5 5 5-5M4 14v6h16v-6"/></svg>
  </a>;
  return <div ref={holder} className="media-preview">
    {src ? <><button type="button" aria-label={label} className="media-open" onClick={() => setOpened(true)}>
      {video ? <><video src={src + '#t=0.001'} preload="auto" muted playsInline /><span aria-hidden="true">▶</span></> : <img src={src} alt="Imagem anexada" />}
    </button>{save}</> : failed ? <button onClick={() => { setFailed(false); retry(n => n + 1); }}>Tentar carregar novamente</button> : <small>Carregando mídia…</small>}
    {opened && <dialog ref={dialog} className="media-viewer" aria-label={label} onClose={() => setOpened(false)}>
      <button autoFocus className="media-close" aria-label="Fechar mídia" onClick={() => dialog.current?.close()}>×</button>{save}
      {video ? <video src={src} autoPlay playsInline controls onError={() => setFailed(true)} /> : <img src={src} alt="Imagem ampliada" />}
      {video && failed && <p>Este vídeo não pôde ser reproduzido neste navegador.</p>}
    </dialog>}
  </div>;
}
