import {
  Injectable,
  Logger,
  OnModuleDestroy,
  OnModuleInit,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { createClient, type RedisClientType } from 'redis';

const CHAT_MESSAGE_CHANNEL = 'divehub:ws:chat.message';
const SESSION_INVALIDATE_CHANNEL = 'divehub:ws:user.session.invalidate';
const ACCESS_REVOKE_CHANNEL = 'divehub:ws:user.access.revoke';

export type ChatMessageFanoutPayload = {
  conversationId: string;
  message: Record<string, unknown>;
};

export type SessionInvalidateFanoutPayload = {
  userId: string;
};

export type AccessRevokeFanoutPayload = {
  userId: string;
  jti: string;
};

/**
 * Cross-pod fanout for raw `ws` chat (Nest `WsAdapter`).
 *
 * Socket.IO's Redis adapter does not apply — this app uses `@nestjs/platform-ws`.
 * When Redis is reachable, publish/subscribe mirrors that multi-pod behaviour for
 * chat delivery and session invalidate. When Redis is unavailable (typical local
 * single-node), callers keep process-local EventEmitter delivery.
 */
@Injectable()
export class ChatRedisFanoutService implements OnModuleInit, OnModuleDestroy {
  private readonly logger = new Logger(ChatRedisFanoutService.name);
  private pub: RedisClientType | null = null;
  private sub: RedisClientType | null = null;
  private _enabled = false;

  private chatMessageHandler:
    | ((payload: ChatMessageFanoutPayload) => void)
    | null = null;
  private sessionInvalidateHandler:
    | ((payload: SessionInvalidateFanoutPayload) => void)
    | null = null;
  private accessRevokeHandler:
    | ((payload: AccessRevokeFanoutPayload) => void)
    | null = null;

  constructor(private readonly config: ConfigService) {}

  /** True when Redis pub/sub is connected — gateway must publish instead of local-only. */
  get enabled(): boolean {
    return this._enabled;
  }

  onChatMessage(handler: (payload: ChatMessageFanoutPayload) => void): void {
    this.chatMessageHandler = handler;
  }

  onSessionInvalidate(
    handler: (payload: SessionInvalidateFanoutPayload) => void,
  ): void {
    this.sessionInvalidateHandler = handler;
  }

  onAccessRevoke(handler: (payload: AccessRevokeFanoutPayload) => void): void {
    this.accessRevokeHandler = handler;
  }

  async onModuleInit(): Promise<void> {
    const redisHost = String(
      this.config.get('REDIS_HOST') ?? 'localhost',
    ).trim();
    const redisPort = Number(this.config.get('REDIS_PORT') ?? 6379);
    const redisPassword = this.config.get<string>('REDIS_PASSWORD')?.trim();
    const nodeEnv = String(this.config.get('NODE_ENV') ?? '')
      .trim()
      .toLowerCase();
    const flag = String(this.config.get('REDIS_REQUIRED') ?? '')
      .trim()
      .toLowerCase();
    const redisRequired =
      flag === '1' ||
      flag === 'true' ||
      flag === 'yes' ||
      nodeEnv === 'production';

    const url = redisPassword
      ? `redis://:${encodeURIComponent(redisPassword)}@${redisHost}:${redisPort}`
      : `redis://${redisHost}:${redisPort}`;

    try {
      const pub = createClient({ url }) as RedisClientType;
      const sub = pub.duplicate() as RedisClientType;
      pub.on('error', (err) => {
        this.logger.warn(`chat redis pub error: ${err?.message ?? err}`);
      });
      sub.on('error', (err) => {
        this.logger.warn(`chat redis sub error: ${err?.message ?? err}`);
      });

      await Promise.all([pub.connect(), sub.connect()]);

      await sub.subscribe(CHAT_MESSAGE_CHANNEL, (raw) => {
        this.dispatchChatMessage(raw);
      });
      await sub.subscribe(SESSION_INVALIDATE_CHANNEL, (raw) => {
        this.dispatchSessionInvalidate(raw);
      });
      await sub.subscribe(ACCESS_REVOKE_CHANNEL, (raw) => {
        this.dispatchAccessRevoke(raw);
      });

      this.pub = pub;
      this.sub = sub;
      this._enabled = true;
      this.logger.log(
        `Chat WS Redis fanout enabled (${redisHost}:${redisPort})`,
      );
    } catch (error) {
      await this.shutdownClients();
      if (redisRequired) {
        throw new Error(
          `Redis required for chat WS fanout but unavailable at ${redisHost}:${redisPort}: ${
            error instanceof Error ? error.message : String(error)
          }`,
        );
      }
      this.logger.warn(
        `Chat WS Redis fanout unavailable at ${redisHost}:${redisPort}; using process-local delivery (dev/single-node)`,
      );
    }
  }

  async onModuleDestroy(): Promise<void> {
    await this.shutdownClients();
  }

  async publishChatMessage(payload: ChatMessageFanoutPayload): Promise<void> {
    if (!this.pub || !this._enabled) {
      return;
    }
    await this.pub.publish(CHAT_MESSAGE_CHANNEL, JSON.stringify(payload));
  }

  async publishSessionInvalidate(
    payload: SessionInvalidateFanoutPayload,
  ): Promise<void> {
    if (!this.pub || !this._enabled) {
      return;
    }
    await this.pub.publish(SESSION_INVALIDATE_CHANNEL, JSON.stringify(payload));
  }

  async publishAccessRevoke(
    payload: AccessRevokeFanoutPayload,
  ): Promise<void> {
    if (!this.pub || !this._enabled) {
      return;
    }
    await this.pub.publish(ACCESS_REVOKE_CHANNEL, JSON.stringify(payload));
  }

  private dispatchChatMessage(raw: string): void {
    if (!this.chatMessageHandler) {
      return;
    }
    try {
      const parsed = JSON.parse(raw) as ChatMessageFanoutPayload;
      if (!parsed?.conversationId || !parsed?.message) {
        return;
      }
      this.chatMessageHandler(parsed);
    } catch (e) {
      this.logger.warn(`invalid chat.message fanout payload: ${e}`);
    }
  }

  private dispatchSessionInvalidate(raw: string): void {
    if (!this.sessionInvalidateHandler) {
      return;
    }
    try {
      const parsed = JSON.parse(raw) as SessionInvalidateFanoutPayload;
      const userId = parsed?.userId?.trim();
      if (!userId) {
        return;
      }
      this.sessionInvalidateHandler({ userId });
    } catch (e) {
      this.logger.warn(`invalid session.invalidate fanout payload: ${e}`);
    }
  }

  private dispatchAccessRevoke(raw: string): void {
    if (!this.accessRevokeHandler) {
      return;
    }
    try {
      const parsed = JSON.parse(raw) as AccessRevokeFanoutPayload;
      const userId = parsed?.userId?.trim();
      const jti = parsed?.jti?.trim();
      if (!userId || !jti) {
        return;
      }
      this.accessRevokeHandler({ userId, jti });
    } catch (e) {
      this.logger.warn(`invalid access.revoke fanout payload: ${e}`);
    }
  }

  private async shutdownClients(): Promise<void> {
    this._enabled = false;
    const clients = [this.sub, this.pub];
    this.sub = null;
    this.pub = null;
    for (const c of clients) {
      if (!c) continue;
      try {
        if (c.isOpen) {
          await c.quit();
        }
      } catch {
        try {
          await c.disconnect();
        } catch {
          // ignore
        }
      }
    }
  }
}
