import { Injectable, Logger } from '@nestjs/common';
import { OnEvent } from '@nestjs/event-emitter';
import { JwtService } from '@nestjs/jwt';
import { InjectRepository } from '@nestjs/typeorm';
import {
  WebSocketGateway,
  WebSocketServer,
  OnGatewayConnection,
  OnGatewayDisconnect,
} from '@nestjs/websockets';
import { IncomingMessage } from 'http';
import { Repository } from 'typeorm';
import { WebSocket, Server } from 'ws';
import { AccessTokenRevokeService } from '../auth/access-token-revoke.service';
import { isAccessJwtPayload } from '../auth/access-jwt-payload.util';
import { ChatParticipant } from './entities/chat-participant.entity';
import { User } from '../users/entities/user.entity';
import { UserAccountStatus } from '../common/statuses';
import { ChatRedisFanoutService } from './chat-redis-fanout.service';

type AuthedSocket = WebSocket & {
  userId?: string;
  /** Access JWT jti — used to tear down this socket on single-device logout. */
  accessJti?: string;
  authTimer?: ReturnType<typeof setTimeout>;
  awaitingAuth?: boolean;
};

@Injectable()
@WebSocketGateway({ path: '/ws/chat', transports: ['websocket'] })
export class ChatGateway implements OnGatewayConnection, OnGatewayDisconnect {
  private readonly logger = new Logger(ChatGateway.name);

  @WebSocketServer()
  server: Server;

  private readonly socketsByUser = new Map<string, Set<AuthedSocket>>();

  constructor(
    private readonly jwt: JwtService,
    private readonly accessRevoke: AccessTokenRevokeService,
    private readonly redisFanout: ChatRedisFanoutService,
    @InjectRepository(ChatParticipant)
    private readonly participantRepository: Repository<ChatParticipant>,
    @InjectRepository(User)
    private readonly userRepository: Repository<User>,
  ) {
    // Register before Redis subscribe completes so early messages are not dropped.
    this.redisFanout.onChatMessage((evt) => {
      void this.broadcastToConversationUsers(evt.conversationId, evt.message);
    });
    this.redisFanout.onSessionInvalidate((evt) => {
      this.disconnectUser(evt.userId);
    });
    this.redisFanout.onAccessRevoke((evt) => {
      this.disconnectUserAccessJti(evt.userId, evt.jti);
    });
  }

  @OnEvent('chat.message')
  handleChatMessage(evt: {
    conversationId: string;
    message: Record<string, unknown>;
  }): void {
    if (this.redisFanout.enabled) {
      // Publish so every pod (including this one) delivers to local sockets.
      void this.redisFanout.publishChatMessage(evt);
      return;
    }
    void this.broadcastToConversationUsers(evt.conversationId, evt.message);
  }

  /** Force-close sockets after ban / password wipe / all-sessions logout. */
  @OnEvent('user.session.invalidate')
  handleSessionInvalidate(evt: { userId?: string }): void {
    const userId = evt?.userId?.trim();
    if (!userId) {
      return;
    }
    if (this.redisFanout.enabled) {
      void this.redisFanout.publishSessionInvalidate({ userId });
      return;
    }
    this.disconnectUser(userId);
  }

  /** Single-device logout: close only sockets bound to the denylisted access jti. */
  @OnEvent('user.access.revoke')
  handleAccessRevoke(evt: { userId?: string; jti?: string }): void {
    const userId = evt?.userId?.trim();
    const jti = evt?.jti?.trim();
    if (!userId || !jti) {
      return;
    }
    if (this.redisFanout.enabled) {
      void this.redisFanout.publishAccessRevoke({ userId, jti });
      return;
    }
    this.disconnectUserAccessJti(userId, jti);
  }

  handleConnection(client: WebSocket, req: IncomingMessage): void {
    void this.authenticateConnection(client as AuthedSocket, req);
  }

  private async authenticateConnection(
    client: AuthedSocket,
    req: IncomingMessage,
  ): Promise<void> {
    try {
      const token = this.extractTokenFromUpgrade(req);
      if (token) {
        await this.bindAuthenticatedSocket(client, token);
        return;
      }

      // Prefer Authorization / first-message auth. Query `?token=` is deprecated
      // but still accepted briefly for older clients.
      client.awaitingAuth = true;
      client.authTimer = setTimeout(() => {
        if (client.awaitingAuth) {
          client.close(4001, 'missing token');
        }
      }, 5_000);

      client.once('message', (raw) => {
        void this.handleFirstAuthMessage(client, raw);
      });
    } catch (e) {
      this.logger.warn(`ws auth failed: ${e}`);
      client.close(4001, 'unauthorized');
    }
  }

  private extractTokenFromUpgrade(req: IncomingMessage): string | null {
    const auth = req.headers.authorization;
    if (typeof auth === 'string') {
      const m = /^Bearer\s+(.+)$/i.exec(auth.trim());
      if (m?.[1]?.trim()) return m[1].trim();
    }

    // Optional: first subprotocol "bearer,<jwt>" for browsers that cannot set headers.
    const proto = req.headers['sec-websocket-protocol'];
    if (typeof proto === 'string') {
      const parts = proto.split(',').map((p) => p.trim());
      for (const p of parts) {
        if (/^bearer,/i.test(p)) {
          const t = p.slice(p.indexOf(',') + 1).trim();
          if (t) return t;
        }
      }
    }

    const host = req.headers.host || '127.0.0.1';
    const url = new URL(req.url || '/', `http://${host}`);
    const q = url.searchParams.get('token')?.trim();
    if (q) {
      // Always reject query JWTs (access logs, proxies, Referer leakage) —
      // including staging. Use Authorization Bearer, Sec-WebSocket-Protocol
      // bearer,<jwt>, or first-message auth.
      this.logger.warn(
        'ws/chat rejected query token (use Authorization Bearer or first-message auth)',
      );
      return null;
    }
    return null;
  }

  private async handleFirstAuthMessage(
    client: AuthedSocket,
    raw: unknown,
  ): Promise<void> {
    try {
      const text =
        typeof raw === 'string'
          ? raw
          : Buffer.isBuffer(raw)
            ? raw.toString('utf8')
            : Array.isArray(raw)
              ? Buffer.concat(raw as Buffer[]).toString('utf8')
              : String(raw);
      const parsed = JSON.parse(text) as {
        type?: string;
        token?: string;
        accessToken?: string;
      };
      if (parsed?.type !== 'auth') {
        client.close(4001, 'missing token');
        return;
      }
      const token = (parsed.token || parsed.accessToken || '').trim();
      if (!token) {
        client.close(4001, 'missing token');
        return;
      }
      await this.bindAuthenticatedSocket(client, token);
    } catch (e) {
      this.logger.warn(`ws first-message auth failed: ${e}`);
      client.close(4001, 'unauthorized');
    }
  }

  private async bindAuthenticatedSocket(
    client: AuthedSocket,
    token: string,
  ): Promise<void> {
    if (client.authTimer) {
      clearTimeout(client.authTimer);
      client.authTimer = undefined;
    }
    client.awaitingAuth = false;

    const payload = this.jwt.verify<{
      sub?: string;
      typ?: string;
      jti?: string;
      purpose?: string;
      iat?: number;
    }>(token);
    // Match JwtStrategy: require typ:access (reject refresh / purpose / typ-less).
    if (!isAccessJwtPayload(payload)) {
      client.close(4001, 'unauthorized');
      return;
    }
    if (
      await this.accessRevoke.isAccessRevoked({
        userId: payload.sub,
        jti: typeof payload.jti === 'string' ? payload.jti : undefined,
        iat: typeof payload.iat === 'number' ? payload.iat : undefined,
      })
    ) {
      client.close(4001, 'unauthorized');
      return;
    }
    const userId = payload.sub;
    const user = await this.userRepository.findOne({ where: { id: userId } });
    if (
      !user ||
      user.deletedAt ||
      user.accountStatus === UserAccountStatus.DELETED ||
      user.accountStatus === UserAccountStatus.SUSPENDED ||
      user.accountStatus === UserAccountStatus.BANNED ||
      user.accountStatus === UserAccountStatus.MERGED
    ) {
      client.close(4001, 'unauthorized');
      return;
    }
    client.userId = userId;
    client.accessJti = payload.jti;
    let set = this.socketsByUser.get(userId);
    if (!set) {
      set = new Set();
      this.socketsByUser.set(userId, set);
    }
    set.add(client);
  }

  handleDisconnect(client: WebSocket): void {
    const sock = client as AuthedSocket;
    if (sock.authTimer) {
      clearTimeout(sock.authTimer);
      sock.authTimer = undefined;
    }
    const userId = sock.userId;
    if (!userId) {
      return;
    }
    const set = this.socketsByUser.get(userId);
    if (!set) {
      return;
    }
    set.delete(client);
    if (set.size === 0) {
      this.socketsByUser.delete(userId);
    }
  }

  disconnectUser(userId: string): void {
    const set = this.socketsByUser.get(userId);
    if (!set) {
      return;
    }
    for (const ws of [...set]) {
      try {
        ws.close(4001, 'session invalidated');
      } catch {
        // ignore
      }
    }
    this.socketsByUser.delete(userId);
  }

  /** Close sockets for one access jti only (other devices stay connected). */
  disconnectUserAccessJti(userId: string, accessJti: string): void {
    const set = this.socketsByUser.get(userId);
    if (!set) {
      return;
    }
    for (const ws of [...set]) {
      if (ws.accessJti !== accessJti) continue;
      try {
        ws.close(4001, 'access revoked');
      } catch {
        // ignore
      }
      set.delete(ws);
    }
    if (set.size === 0) {
      this.socketsByUser.delete(userId);
    }
  }

  private async broadcastToConversationUsers(
    conversationId: string,
    message: Record<string, unknown>,
  ): Promise<void> {
    const parts = await this.participantRepository.find({
      where: { conversationId },
    });
    const payload = JSON.stringify({ type: 'chat.message', message });
    for (const p of parts) {
      if (p.participantType !== 'user') {
        continue;
      }
      const set = this.socketsByUser.get(p.participantId);
      if (!set) {
        continue;
      }
      for (const ws of set) {
        if (ws.readyState === WebSocket.OPEN) {
          ws.send(payload);
        }
      }
    }
  }
}
