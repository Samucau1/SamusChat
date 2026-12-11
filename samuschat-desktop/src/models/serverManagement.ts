import type { ApiServer, Channel, Member } from './apiRepository';
export const permissions = {
  READ_CHANNEL: 'Ver canais e histórico', SEND_MESSAGES: 'Enviar mensagens', JOIN_VOICE: 'Entrar em chamadas', STREAM: 'Usar câmera e transmitir',
  INVITE_MEMBERS: 'Criar e gerenciar convites', MANAGE_CHANNELS: 'Gerenciar canais', MANAGE_ROLES: 'Gerenciar cargos', MODERATE_MEMBERS: 'Moderar membros',
  MANAGE_SERVER: 'Editar servidor', MANAGE_BOTS: 'Gerenciar bots', VIEW_AUDIT: 'Consultar histórico administrativo',
} as const;
export type Permission = keyof typeof permissions;
export interface CustomRole { id: string; name: string; color: string; position: number; permissions: Permission[] }
export interface Ban { id: number; userEmail: string; reason: string; actorEmail: string; createdAt: string }
export interface Audit { id: number; actorEmail: string; action: string; target?: string; detail: string; createdAt: string }
export interface Management { channels: Channel[]; roles: CustomRole[]; members: Member[]; bans: Ban[]; audit: Audit[]; myPermissions: Permission[] }
export interface ServerSettingsData { name: string; description: string; welcomeChannelId: number | null; antiSpam: boolean }
export interface ChannelSettingsData { name: string; position: number; archived: boolean; privateChannel: boolean; allowedRoles: string[]; slowModeSeconds: number }
export function can(server: ApiServer | undefined, permission: Permission) {
  if (!server) return false;
  if (server.myPermissions) return server.myPermissions.includes(permission);
  return server.myRole === 'ADMIN' || (server.myRole === 'MOD' && ['MODERATE_MEMBERS','VIEW_AUDIT'].includes(permission)) || ['READ_CHANNEL','SEND_MESSAGES','JOIN_VOICE','STREAM'].includes(permission);
}
