export function ParticipantStatus({ muted, cameraEnabled, sharing, compact = false }: {
  muted?: boolean | null; cameraEnabled?: boolean | null; sharing?: boolean | null; compact?: boolean;
}) {
  if (!muted && !cameraEnabled && !sharing) return null;
  return <span className={`participant-status${compact ? ' compact' : ''}`}>
    {muted && <span className="participant-status-item is-muted" title="Microfone silenciado"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="9" y="2" width="6" height="12" rx="3" /><path d="M5 10v2a7 7 0 0 0 14 0M12 19v3M8 22h8M3 3l18 18" /></svg><span>Microfone silenciado</span></span>}
    {cameraEnabled && <span className="participant-status-item" title="Câmera ligada"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="2" y="5" width="14" height="14" rx="2" /><path d="m16 10 6-4v12l-6-4" /></svg><span>Câmera ligada</span></span>}
    {sharing && <span className="participant-status-item is-sharing" title="Transmitindo tela"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="2" y="3" width="20" height="14" rx="2" /><path d="M8 21h8M12 17v4M8 10l4-4 4 4M12 6v8" /></svg><span>Transmitindo tela</span></span>}
  </span>;
}
