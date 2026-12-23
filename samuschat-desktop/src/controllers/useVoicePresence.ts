import { useEffect, useState } from 'react';
import { ApiRepository, type VoicePresence } from '../models/apiRepository';
import { reconnectingClient, recoveryTask } from '../models/recovery';

export function useVoicePresence(api: ApiRepository, serverId: number | null, activeChannel?: number) {
  const [snapshot, setSnapshot] = useState<{ serverId: number; rooms: VoicePresence[] } | null>(null);
  useEffect(() => {
    setSnapshot(null);
    if (serverId === null) return;
    const abort = new AbortController();
    const recovery = recoveryTask(async () => {
      try {
        const rooms = await api.voicePresence(serverId, abort.signal);
        if (!abort.signal.aborted) setSnapshot({ serverId, rooms });
        recovery.reset();
      } catch {
        // Hide stale avatars while offline or after permissions are revoked.
        if (!abort.signal.aborted) setSnapshot(null);
      }
    }, () => true, () => !document.hidden && navigator.onLine, 10000, 60000);
    const refresh = () => { void recovery.request(); };
    const url = new URL('/ws/websocket', window.location.href); url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:';
    const session = reconnectingClient({ brokerURL: url.href, connectionTimeout: 10000,
      beforeConnect: () => { session.client.connectHeaders = { Authorization: `Bearer ${api.token}` }; },
      onConnect: () => {
        if (abort.signal.aborted) return;
        session.client.subscribe(`/topic/server/${serverId}/voice-presence`, refresh);
        recovery.reset(); refresh();
      },
      onWebSocketClose: () => { if (!abort.signal.aborted) refresh(); },
      onStompError: () => { session.client.forceDisconnect(); },
    });
    const offline = () => { setSnapshot(null); session.client.forceDisconnect(); };
    // Snapshots also reconcile expiry and events missed while the socket was unavailable.
    session.client.activate();
    refresh();
    window.addEventListener('focus', refresh);
    window.addEventListener('online', refresh);
    window.addEventListener('offline', offline);
    document.addEventListener('visibilitychange', refresh);
    return () => {
      abort.abort(); recovery.stop(); session.stop();
      window.removeEventListener('focus', refresh);
      window.removeEventListener('online', refresh);
      window.removeEventListener('offline', offline);
      document.removeEventListener('visibilitychange', refresh);
    };
  }, [api, serverId, activeChannel]);
  return snapshot?.serverId === serverId ? snapshot.rooms : [];
}
