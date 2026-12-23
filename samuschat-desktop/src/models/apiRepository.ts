export interface PublicProfile { publicId: string; username: string; avatarUrl?: string; bannerUrl?: string; backgroundUrl?: string; accentColor?: string; bio?: string; relationship: 'SELF' | 'NONE' | 'FRIEND' | 'INCOMING' | 'OUTGOING' }
export interface User { publicId?: string; id: number; username: string; email: string; avatarUrl?: string; bannerUrl?: string; backgroundUrl?: string; accentColor?: string; bio?: string }
export interface Channel { id: number; name: string; type: string; position?: number; archived?: boolean; privateChannel?: boolean; allowedRoles?: string[]; slowModeSeconds?: number }
export interface ApiServer { spaceType?: 'COMMUNITY' | 'WORK'; premiumPlan?: 'TEST'; premiumSeatLimit?: number; premiumSeatsUsed?: number; premiumInThisSpace?: boolean; id: number; inviteCode?: string; myRole?: MemberRole; myPermissions?: string[]; myMutedUntil?: string; welcomeChannelId?: number | null; antiSpam?: boolean; name: string; description?: string; ownerEmail?: string; channels: Channel[]; iconUrl?: string; bannerUrl?: string; backgroundUrl?: string; accentColor?: string }
export interface ServerInvite { id: string; serverId: number; serverName: string; description?: string; iconUrl?: string; expiresAt: string; maxUses: number; uses: number; revoked: boolean; member: boolean; token?: string }
export interface ServerBot { id: string; name: string; owner: boolean; enabled: boolean; readMessages: boolean; sendMessages: boolean; token?: string }
export interface Contact { email: string; username: string; avatarUrl?: string }
export type MemberRole = 'ADMIN' | 'MOD' | 'USER';
export interface Member { id: number; userEmail: string; username: string; avatarUrl?: string; role: MemberRole; customRoleId?: string | null; mutedUntil?: string | null; joinedAt: string }
export interface VoiceMediaState { muted: boolean; cameraEnabled: boolean; sharing: boolean }
export interface VoiceParticipant extends Contact { muted?: boolean | null; cameraEnabled?: boolean | null; sharing?: boolean | null }
export interface VoiceRoom { channelId: number; participants: VoiceParticipant[]; sessions: CallSession[]; capacity: number; canStream?: boolean }
export interface VoicePresence { channelId: number; participants: VoiceParticipant[] }
export interface ApiMessage { senderBot?: boolean; editedAt?: string | null; recipientEmail?: string; id: number; content: string | null; senderEmail: string; senderUsername: string; senderAvatarUrl?: string; createdAt: string; attachmentUrl?: string; attachmentType?: string; attachmentName?: string; type?: string }
export interface CallSession { id: string; caller: string; callee: string; state: string; offer: string | null; answer: string | null; channelId: number | null }
export class ApiError extends Error { constructor(message: string, public status: number, public retryAfterMs = 0) { super(message); } }
export class ApiRepository {
  unreadDirect(signal?: AbortSignal) { return this.request<import('./directInbox').UnreadSummary[]>('/api/direct-messages/unread', {signal}); }
  readDirect(contact:string, throughId:number) { return this.post<number>(`/api/direct-messages/read?contact=${encodeURIComponent(contact)}&throughId=${throughId}`, {}); }
  private renewing: Promise<void> | null = null;
  private retryUntil = new Map<string, number>();
  constructor(public token = '', public refreshToken = '', private onSession?: (session: {token: string; refreshToken: string}) => void) {}
  remember(token: string, refreshToken = '') {
    this.token = token; this.refreshToken = refreshToken;
    this.onSession?.({ token, refreshToken });
  }
  async rememberSession() {
    if (!this.token || this.refreshToken) return;
    const previous = this.token;
    const result = await this.post<{ token: string; refreshToken: string }>('/api/auth/session');
    if (this.token === previous) this.remember(result.token, result.refreshToken);
  }
  private renew() {
    if (this.renewing) return this.renewing;
    const token = this.token, refreshToken = this.refreshToken;
    this.renewing = (async () => {
      let response: Response;
      try {
        response = await fetch('/api/auth/refresh', { method: 'POST', headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ refreshToken }), signal: AbortSignal.timeout(30000) });
      } catch { throw new ApiError('Não foi possível renovar a sessão. Confira sua conexão e tente novamente.', 0); }
      const envelope = await response.json().catch(() => null);
      if (this.token !== token || this.refreshToken !== refreshToken) return;
      if (response.status === 401) throw new ApiError('Sua sessão expirou. Entre novamente na conta.', 401);
      if (!response.ok || !envelope?.success || !envelope.data?.token) throw new ApiError('Não foi possível renovar a sessão. Tente novamente.', response.status || 0);
      this.remember(envelope.data.token, refreshToken);
    })().finally(() => { this.renewing = null; });
    return this.renewing;
  }
  private async authenticatedFetch(path: string, init: RequestInit = {}, retry = true): Promise<Response> {
    const bucket = path.startsWith('/api/calls') ? 'calls' : /\/api\/channels\/\d+\/call(?:\/|$)/.test(path) ? 'rooms' : 'general';
    const wait = (this.retryUntil.get(bucket) ?? 0) - Date.now();
    if (wait > 0) throw new ApiError('Aguardando o servidor liberar novas tentativas.', 429, wait);
    const headers = new Headers(init.headers);
    if (this.token) headers.set('Authorization', `Bearer ${this.token}`);
    if (init.body && !(init.body instanceof FormData)) headers.set('Content-Type', 'application/json');
    let response: Response;
    const timeout = init.body instanceof FormData ? 180000 : bucket === 'calls' || bucket === 'rooms' ? 10000 : 30000;
    try { response = await fetch(path, { ...init, headers, signal: init.signal ? AbortSignal.any([init.signal, AbortSignal.timeout(timeout)]) : AbortSignal.timeout(timeout) }); }
    catch { throw new ApiError('Não foi possível acessar o servidor. Confira sua conexão e tente novamente.', 0); }
    if (response.status === 429) {
      const seconds = Number(response.headers.get('Retry-After') ?? response.headers.get('X-Rate-Limit-Retry-After') ?? '1');
      this.retryUntil.set(bucket, Date.now() + (Number.isFinite(seconds) ? Math.max(1, Math.min(3600, seconds)) : 1) * 1000);
    }
    if (response.status === 401 && retry && this.token && this.refreshToken &&
        (!path.startsWith('/api/auth/') || path === '/api/auth/logout' || path === '/api/auth/session')) {
      if (headers.get('Authorization') === `Bearer ${this.token}`) await this.renew();
      return this.authenticatedFetch(path, init, false);
    }
    return response;
  }
  async request<T>(path: string, init: RequestInit = {}): Promise<T> {
    const response = await this.authenticatedFetch(path, init);
    const envelope = await response.json().catch(() => null);
    if (!response.ok || !envelope?.success) throw new ApiError(envelope?.error || envelope?.message || 'Não foi possível concluir a solicitação.', response.status);
    return envelope.data as T;
  }
  post<T>(path: string, body?: unknown) { return this.request<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) }); }
  login(email: string, password: string) { return this.post<{ token: string; refreshToken?: string }>('/api/auth/login', { email, password }); }
  logout() { return this.post<void>('/api/auth/logout'); }
  async attachment(value: string) {
    const url = new URL(value, window.location.origin);
    if (!/^\/uploads\/[0-9a-f-]{36}\.[a-z0-9]+$/.test(url.pathname)) throw new ApiError('Anexo inválido.', 0);
    const response = await this.authenticatedFetch(url.pathname);
    if (!response.ok) throw new ApiError('Não foi possível acessar este anexo.', response.status);
    if (Number(response.headers.get('Content-Length') ?? 0) > 10 * 1024 * 1024) throw new ApiError('Anexo maior que 10 MB.', 0);
    return response.blob();
  }
  register(username: string, email: string, password: string) { return this.post<{ token: string; refreshToken?: string }>('/api/auth/register', { username, email, password }); }
  googleLogin(idToken: string, password?: string) { return this.post<{ token: string }>('/api/auth/google', { idToken, password }); }
  googleConfig() { return this.request<{ clientId: string }>('/api/auth/google/config'); }
  googleGis(credential: string, csrfToken: string, password?: string) { return this.post<{ token: string; refreshToken?: string }>('/api/auth/google/gis', { credential, g_csrf_token: csrfToken, password }); }
  requestRecovery(email: string) { return this.post<string>('/api/auth/password/request', { email }); }
  verifyRecovery(email: string, code: string) { return this.post<{ resetToken: string }>('/api/auth/password/verify', { email, code }); }
  resetPassword(email: string, resetToken: string, password: string) { return this.post<string>('/api/auth/password/reset', { email, resetToken, password }); }
  publicProfile(id: string, signal?: AbortSignal) { return this.request<PublicProfile>(`/api/friends/profiles/${encodeURIComponent(id)}`, { signal }); }
  profile() { return this.request<User>('/api/users/me'); }
  saveProfile(name: string) { return this.request<User>(`/api/users/me/username?newUsername=${encodeURIComponent(name)}`, { method: 'PUT' }); }
  saveAppearance(bio: string, accentColor: string) { return this.request<User>('/api/users/me/appearance', { method: 'PUT', body: JSON.stringify({ bio, accentColor }) }); }
  saveServerAppearance(id: number, accentColor: string) { return this.request<ApiServer>(`/api/servers/${id}/appearance`, { method: 'PUT', body: JSON.stringify({ accentColor }) }); }
  profileMedia(slot: 'avatar' | 'banner' | 'background', file: File | null) { return this.appearanceMedia<User>(`/api/users/me/media/${slot}`, file); }
  serverMedia(id: number, slot: 'icon' | 'banner' | 'background', file: File | null) { return this.appearanceMedia<ApiServer>(`/api/servers/${id}/media/${slot}`, file); }
  private appearanceMedia<T>(path: string, file: File | null) {
    if (!file) return this.request<T>(path, { method: 'DELETE' });
    if (!['image/png', 'image/jpeg', 'image/gif'].includes(file.type) || !file.size || file.size > 4 * 1024 * 1024 || (file.type === 'image/gif' && file.size > 2 * 1024 * 1024)) throw new ApiError('Use PNG/JPG de até 4 MB ou GIF de até 2 MB.', 0);
    const body = new FormData(); body.append('file', file);
    return this.request<T>(path, { method: 'POST', body });
  }
  servers() { return this.request<ApiServer[]>('/api/servers'); }
  management(id: number) { return this.request<import('./serverManagement').Management>(`/api/servers/${id}/management`); }
  saveServerSettings(id: number, data: import('./serverManagement').ServerSettingsData) { return this.request<void>(`/api/servers/${id}/management`, { method: 'PUT', body: JSON.stringify(data) }); }
  saveChannelSettings(id: number, channelId: number, data: import('./serverManagement').ChannelSettingsData) { return this.request<Channel>(`/api/servers/${id}/management/channels/${channelId}`, { method: 'PUT', body: JSON.stringify(data) }); }
  saveCustomRole(id: number, roleId: string | null, data: Omit<import('./serverManagement').CustomRole,'id'>) { return this.request<import('./serverManagement').CustomRole>(`/api/servers/${id}/management/roles${roleId ? '/' + encodeURIComponent(roleId) : ''}`, { method: roleId ? 'PUT' : 'POST', body: JSON.stringify(data) }); }
  deleteCustomRole(id: number, roleId: string) { return this.request<void>(`/api/servers/${id}/management/roles/${encodeURIComponent(roleId)}`, { method: 'DELETE' }); }
  assignCustomRole(id: number, userEmail: string, roleId: string | null) { return this.request<void>(`/api/servers/${id}/management/assignment`, { method: 'PUT', body: JSON.stringify({ userEmail, roleId }) }); }
  moderateMember(id: number, userEmail: string, action: string, reason: string, minutes = 0) { return this.post<void>(`/api/servers/${id}/management/moderation`, { userEmail, action, reason, minutes }); }
  server(id: number) { return this.request<ApiServer>(`/api/servers/${id}`); }
  members(id: number) { return this.request<Member[]>(`/api/servers/${id}/members`); }
  voicePresence(id: number, signal?: AbortSignal) { return this.request<VoicePresence[]>(`/api/servers/${id}/voice-presence`, { signal }); }
  updateRole(id: number, userEmail: string, role: MemberRole) { return this.request<Member>(`/api/servers/${id}/members/role`, { method: 'PUT', body: JSON.stringify({ userEmail, role }) }); }
  removeMember(id: number, email: string) { return this.request<void>(`/api/servers/${id}/members/${encodeURIComponent(email)}`, { method: 'DELETE' }); }
  contacts() { return this.request<Contact[]>('/api/calls/contacts'); }
  directContacts() { return this.request<Contact[]>('/api/direct-messages/contacts'); }
  friends(signal?: AbortSignal) { return this.request<PublicProfile[]>('/api/friends', { signal }); }
  searchFriends(q: string, signal?: AbortSignal) { return this.request<PublicProfile[]>(`/api/friends/search?q=${encodeURIComponent(q)}`, { signal }); }
  friendAction(id: string, action: 'request' | 'accept' | 'remove') {
    return action === 'remove' ? this.request<PublicProfile>(`/api/friends/${encodeURIComponent(id)}`, { method: 'DELETE' }) : this.post<PublicProfile>(`/api/friends/${encodeURIComponent(id)}/${action}`, {});
  }

  workCapabilities() { return this.request<{testTeamsEnabled:boolean}>('/api/work-spaces/capabilities'); }
  createTestTeam(name:string, description:string) { return this.post<ApiServer>('/api/work-spaces/test-team',{name,description}); }
  createServer(name: string, description: string) { return this.post<ApiServer>('/api/servers', { name, description }); }
  joinServer(code: string) { return this.post<string>('/api/servers/join', { code }); }
  serverInvites(id: number) { return this.request<ServerInvite[]>(`/api/servers/${id}/invites`); }
  createServerInvite(id: number, hours: number, maxUses: number) { return this.post<ServerInvite>(`/api/servers/${id}/invites`, { hours, maxUses }); }
  revokeServerInvite(id: number, inviteId: string) { return this.request<void>(`/api/servers/${id}/invites/${encodeURIComponent(inviteId)}`, { method: 'DELETE' }); }
  previewServerInvite(token: string, signal?: AbortSignal) { return this.request<ServerInvite>('/api/server-invites/preview', { method: 'POST', body: JSON.stringify({ token }), signal }); }
  acceptServerInvite(token: string) { return this.post<ServerInvite>('/api/server-invites/join', { token }); }
  serverBots(id: number) { return this.request<ServerBot[]>(`/api/servers/${id}/bots`); }
  createServerBot(id: number, name: string, readMessages: boolean, sendMessages: boolean) { return this.post<ServerBot>(`/api/servers/${id}/bots`, { name, readMessages, sendMessages }); }
  installServerBot(id: number, botId: string, readMessages: boolean, sendMessages: boolean) { return this.post<ServerBot>(`/api/servers/${id}/bots/install`, { botId, readMessages, sendMessages }); }
  botCredential(id: number, botId: string, revoke: boolean) { return this.request<ServerBot>(`/api/servers/${id}/bots/${encodeURIComponent(botId)}/token`, { method: revoke ? 'DELETE' : 'POST' }); }
  uninstallServerBot(id: number, botId: string) { return this.request<void>(`/api/servers/${id}/bots/${encodeURIComponent(botId)}`, { method: 'DELETE' }); }
  createChannel(id: number, name: string, type: 'TEXT' | 'VOICE' = 'TEXT') { return this.post<Channel>(`/api/servers/${id}/channels`, { name, type }); }
  editMessage(conversation: { channelId?: number; contact?: string }, id: number, content: string) {
    const path = conversation.channelId !== undefined ? `/api/channels/${conversation.channelId}/messages/${id}` :
      `/api/direct-messages/${id}?contact=${encodeURIComponent(conversation.contact!)}`;
    return this.request<ApiMessage>(path, { method: 'PUT', body: JSON.stringify({ content }) });
  }
  deleteMessage(channelId: number, messageId: number) { return this.request<void>(`/api/channels/${channelId}/messages/${messageId}`, { method: 'DELETE' }); }
  deleteFile(fileUrl: string) { return this.request<void>(`/api/files?fileUrl=${encodeURIComponent(fileUrl)}`, { method: 'DELETE' }); }
  registerDevice(fcmToken: string) { return this.post<void>('/api/devices/register', { fcmToken }); }
  webPushStatus() { return this.request<{enabled:boolean}>('/api/devices/web-push/status'); }
  unregisterDevice(fcmToken: string) { return this.request<void>(`/api/devices/unregister?fcmToken=${encodeURIComponent(fcmToken)}`, { method: 'DELETE' }); }
  joinCallRoom(id: number) { return this.post<VoiceRoom>(`/api/channels/${id}/call/join`); }
  callRoom(id: number) { return this.request<VoiceRoom>(`/api/channels/${id}/call`); }
  roomMedia(id: number, state: VoiceMediaState) { return this.request<boolean>(`/api/channels/${id}/call/media`, { method: 'PUT', body: JSON.stringify(state) }); }
  reconnectRoomPeer(id: number, sessionId: string) { return this.post<boolean>(`/api/channels/${id}/call/sessions/${encodeURIComponent(sessionId)}/reconnect`); }
  leaveCallRoom(id: number) { return this.post<string>(`/api/channels/${id}/call/leave`); }
  history(conversation: { channelId?: number; contact?: string }, page = 0, signal?: AbortSignal, afterId?: number) {
    const path = conversation.channelId !== undefined ? `/api/channels/${conversation.channelId}/messages?page=${page}&size=50` : `/api/direct-messages?contact=${encodeURIComponent(conversation.contact!)}&page=${page}`;
    return this.request<ApiMessage[]>(path + (afterId === undefined ? '' : `&afterId=${afterId}`), { signal });
  }
  send(conversation: { channelId?: number; contact?: string }, content: string) {
    return this.post<ApiMessage>(conversation.channelId !== undefined ? `/api/channels/${conversation.channelId}/messages` : `/api/direct-messages?contact=${encodeURIComponent(conversation.contact!)}`, { content });
  }
  upload(channelId: number, file: File, content: string) {
    const form = new FormData(); form.append('file', file); if (content) form.append('content', content);
    return this.request<ApiMessage>(`/api/channels/${channelId}/upload`, { method: 'POST', body: form });
  }
  calls() { return this.request<CallSession[]>('/api/calls'); }
  call(id: string) { return this.request<CallSession>(`/api/calls/${id}`); }
  invite(callee: string) { return this.post<CallSession>('/api/calls', { callee, requestId: crypto.randomUUID() }); }
  callAction(id: string, action: string, sdp?: string) { return this.post<CallSession>(`/api/calls/${id}`, { action, sdp }); }
  ice() { return this.request<RTCIceServer[]>('/api/calls/ice'); }
}
export function mergeApiMessages(current: ApiMessage[], incoming: ApiMessage[]) {
  const byId = new Map(current.map(message => [message.id, message]));
  for (const message of incoming) {
    const existing = byId.get(message.id);
    if (!existing?.editedAt || (message.editedAt && message.editedAt >= existing.editedAt)) byId.set(message.id, message);
  }
  return [...byId.values()].sort((a, b) => a.createdAt.localeCompare(b.createdAt) || a.id - b.id);
}
export function attachmentHref(value: string | undefined): string | undefined {
  if (!value) return undefined;
  try {
    const url = new URL(value, window.location.origin);
    if (!['http:', 'https:'].includes(url.protocol)) return undefined;
    return url.pathname.startsWith('/uploads/') ? url.pathname + url.search : url.href;
  } catch { return undefined; }
}
