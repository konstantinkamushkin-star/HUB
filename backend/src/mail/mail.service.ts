import { Injectable, Logger } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import * as nodemailer from 'nodemailer';

@Injectable()
export class MailService {
  private readonly logger = new Logger(MailService.name);

  constructor(private readonly config: ConfigService) {}

  /** True if password reset / welcome emails can be sent (same rules as transporter + From). */
  isSmtpConfigured(): boolean {
    const host = this.config.get<string>('SMTP_HOST')?.trim();
    const user = this.config.get<string>('SMTP_USER')?.trim();
    const pass = this.config.get<string>('SMTP_PASSWORD')?.trim();
    const from =
      this.config.get<string>('SMTP_FROM')?.trim() ||
      this.config.get<string>('SMTP_USER')?.trim();
    return !!(host && user && pass && from);
  }

  private transporter(): nodemailer.Transporter | null {
    const host = this.config.get<string>('SMTP_HOST')?.trim();
    const user = this.config.get<string>('SMTP_USER')?.trim();
    const pass = this.config.get<string>('SMTP_PASSWORD')?.trim();
    if (!host || !user || !pass) {
      return null;
    }
    const portRaw = this.config.get<string | number>('SMTP_PORT');
    const port =
      typeof portRaw === 'number'
        ? portRaw
        : parseInt(String(portRaw ?? '587'), 10) || 587;
    const secure = port === 465;
    const tlsServername =
      this.config.get<string>('SMTP_TLS_SERVERNAME')?.trim() || host;
    return nodemailer.createTransport({
      host,
      port,
      secure,
      requireTLS: !secure && port === 587,
      auth: { user, pass },
      connectionTimeout: 20_000,
      greetingTimeout: 20_000,
      socketTimeout: 25_000,
      tls: { servername: tlsServername },
    });
  }

  private smtpFailureDetails(e: unknown): string {
    if (e === null || typeof e !== 'object') {
      return '';
    }
    const o = e as Record<string, unknown>;
    const parts: string[] = [];
    if (typeof o.code === 'string') {
      parts.push(`code=${o.code}`);
    }
    if (typeof o.responseCode === 'number') {
      parts.push(`responseCode=${o.responseCode}`);
    }
    if (typeof o.command === 'string') {
      parts.push(`command=${o.command}`);
    }
    if (typeof o.response === 'string' && o.response.length < 600) {
      parts.push(
        `response=${o.response.replace(/\r?\n/g, ' ').trim().slice(0, 500)}`,
      );
    }
    return parts.length ? ` ${parts.join(' ')}` : '';
  }

  async sendPartnerWelcome(params: {
    to: string;
    temporaryPassword: string;
    businessName: string;
    appName?: string;
  }): Promise<void> {
    const app = params.appName ?? 'DiveHub';
    const subject = `${app}: доступ к кабинету партнёра`;
    const text = `Здравствуйте!\n\nВаша заявка для «${params.businessName}» одобрена.\n\n` +
      `Вход в приложение ${app}:\n  Email: ${params.to}\n  Временный пароль: ${params.temporaryPassword}\n\n` +
      `При первом входе приложение попросит сменить пароль.\n\n` +
      `Если вы не подавали заявку, проигнорируйте это письмо.\n`;

    const html = `<p>Здравствуйте!</p>
<p>Заявка для <strong>${escapeHtml(params.businessName)}</strong> одобрена.</p>
<p>Вход в приложение <strong>${escapeHtml(app)}</strong>:</p>
<ul><li><b>Email:</b> ${escapeHtml(params.to)}</li>
<li><b>Временный пароль:</b> <code>${escapeHtml(params.temporaryPassword)}</code></li></ul>
<p>При первом входе вы смените пароль в приложении.</p>`;

    const from =
      this.config.get<string>('SMTP_FROM')?.trim() ||
      this.config.get<string>('SMTP_USER')?.trim();
    const tx = this.transporter();
    if (!tx || !from) {
      this.logger.error(
        `SMTP не настроен — partner welcome не отправлен (${params.to}). Credentials were not delivered.`,
      );
      throw new Error(
        'SMTP is not configured; partner welcome email cannot be sent',
      );
    }
    try {
      await tx.sendMail({
        from,
        to: params.to,
        subject,
        text,
        html,
      });
      this.logger.log(`Partner welcome email sent to ${params.to}`);
    } catch (e) {
      this.logger.error(
        `sendMail partner welcome failed for ${params.to}: ${
          e instanceof Error ? e.message : String(e)
        }${this.smtpFailureDetails(e)}`,
      );
      throw e;
    }
  }

  /** Generic 6-digit security OTP (email change / OAuth link / account delete). */
  async sendSecurityCode(params: {
    to: string;
    code: string;
    purpose:
      | 'email_change'
      | 'oauth_link'
      | 'account_delete'
      | 'password_reset'
      | 'partner_registration';
    appName?: string;
    validMinutes?: number;
  }): Promise<boolean> {
    const app = params.appName ?? 'DiveHub';
    const mins = params.validMinutes ?? 15;
    const purposeLabel =
      params.purpose === 'email_change'
        ? 'подтверждения смены email'
        : params.purpose === 'oauth_link'
          ? 'привязки входа через Google/Apple'
          : params.purpose === 'account_delete'
            ? 'удаления аккаунта'
            : params.purpose === 'partner_registration'
              ? 'заявки партнёра'
              : 'восстановления пароля';
    const subject = `${app}: код ${purposeLabel}`;
    const text =
      `Код ${purposeLabel}: ${params.code}\n\n` +
      `Действителен ${mins} минут.\n\n` +
      `Если вы не запрашивали это действие, проигнорируйте письмо.\n`;
    const html = `<p>Код ${escapeHtml(purposeLabel)} в <strong>${escapeHtml(app)}</strong>:</p>
<p style="font-size:22px;letter-spacing:4px;"><code>${escapeHtml(params.code)}</code></p>
<p>Действителен <strong>${mins}</strong> минут.</p>
<p>Если вы не запрашивали это действие, проигнорируйте письмо.</p>`;

    return this.sendOtpMail({
      to: params.to,
      subject,
      text,
      html,
      code: params.code,
      logLabel: params.purpose,
    });
  }

  /** Код сброса пароля (6 цифр). Возвращает false, если SMTP не настроен. */
  async sendPasswordReset(params: {
    to: string;
    code: string;
    appName?: string;
    validMinutes?: number;
  }): Promise<boolean> {
    return this.sendSecurityCode({
      ...params,
      purpose: 'password_reset',
    });
  }

  private async sendOtpMail(params: {
    to: string;
    subject: string;
    text: string;
    html: string;
    code: string;
    logLabel: string;
  }): Promise<boolean> {
    const from =
      this.config.get<string>('SMTP_FROM')?.trim() ||
      this.config.get<string>('SMTP_USER')?.trim();
    const tx = this.transporter();
    if (!tx || !from) {
      const isDevelopment =
        this.config.get<string>('NODE_ENV') === 'development';
      if (isDevelopment) {
        this.logger.warn(
          `SMTP не настроен — OTP (${params.logLabel}) не отправлен (${params.to}). Код (dev only): ${params.code}`,
        );
      } else {
        this.logger.warn(
          `SMTP не настроен — OTP (${params.logLabel}) не отправлен (${params.to}). Code stored in DB only.`,
        );
      }
      return false;
    }
    try {
      await tx.sendMail({
        from,
        to: params.to,
        subject: params.subject,
        text: params.text,
        html: params.html,
      });
      this.logger.log(`OTP email (${params.logLabel}) sent to ${params.to}`);
      return true;
    } catch (e) {
      this.logger.error(
        `sendMail OTP (${params.logLabel}) failed for ${params.to}: ${
          e instanceof Error ? e.message : String(e)
        }${this.smtpFailureDetails(e)}`,
      );
      throw e;
    }
  }

  /** Invite someone added to a trip by name/email (may not have the app yet). */
  async sendTripParticipantInvite(params: {
    to: string;
    inviteeName?: string;
    inviterName: string;
    tripTitle: string;
    appStoreUrl?: string;
    googlePlayUrl?: string;
    appName?: string;
  }): Promise<boolean> {
    const app = params.appName ?? 'DiveHub';
    const appStore =
      params.appStoreUrl?.trim() ||
      this.config.get<string>('APP_STORE_URL')?.trim() ||
      'https://apps.apple.com/app/id6762673768';
    const googlePlay =
      params.googlePlayUrl?.trim() ||
      this.config.get<string>('GOOGLE_PLAY_URL')?.trim() ||
      'https://play.google.com/store/apps/details?id=com.divehub.app';
    const trip = params.tripTitle.trim() || 'поездку';
    const inviter = params.inviterName.trim() || 'Участник DiveHub';
    const invitee = params.inviteeName?.trim() || '';
    const hello = invitee ? `Здравствуйте, ${invitee}!` : 'Здравствуйте!';
    const subject = `${app}: вас добавили в поездку «${trip}»`;
    const text =
      `${hello}\n\n` +
      `${inviter} добавил вас в поездку «${trip}» для пользования всеми функциями.\n\n` +
      `Скачайте и зарегистрируйтесь в приложении ${app}:\n` +
      `App Store: ${appStore}\n` +
      `Google Play: ${googlePlay}\n`;
    const html = `<p>${escapeHtml(hello)}</p>
<p><strong>${escapeHtml(inviter)}</strong> добавил вас в поездку
<strong>«${escapeHtml(trip)}»</strong> для пользования всеми функциями.</p>
<p>Скачайте и зарегистрируйтесь в приложении <strong>${escapeHtml(app)}</strong>:</p>
<ul>
<li><a href="${escapeHtml(appStore)}">App Store</a></li>
<li><a href="${escapeHtml(googlePlay)}">Google Play</a></li>
</ul>`;

    const from =
      this.config.get<string>('SMTP_FROM')?.trim() ||
      this.config.get<string>('SMTP_USER')?.trim();
    const tx = this.transporter();
    if (!tx || !from) {
      this.logger.warn(
        `SMTP не настроен — invite trip email не отправлен (${params.to})`,
      );
      return false;
    }
    try {
      await tx.sendMail({
        from,
        to: params.to,
        subject,
        text,
        html,
      });
      this.logger.log(`Trip participant invite sent to ${params.to}`);
      return true;
    } catch (e) {
      this.logger.error(
        `sendMail trip invite failed for ${params.to}: ${
          e instanceof Error ? e.message : String(e)
        }${this.smtpFailureDetails(e)}`,
      );
      return false;
    }
  }

  /** Confirmation to the person who submitted «Стать партнёром». */
  async sendPartnerApplicationReceived(params: {
    to: string;
    businessName: string;
    kind: 'dive_center' | 'shop';
    isClaim?: boolean;
    appName?: string;
  }): Promise<boolean> {
    const app = params.appName ?? 'DiveHub';
    const name = params.businessName.trim() || 'вашу организацию';
    const kindLabel =
      params.kind === 'shop' ? 'магазин снаряжения' : 'дайв-центр';
    const claimLine = params.isClaim
      ? `Вы запросили партнёрство по карточке «${name}» в каталоге ${app}.`
      : `Вы подали заявку на партнёрство для ${kindLabel} «${name}».`;
    const appStore =
      this.config.get<string>('APP_STORE_URL')?.trim() ||
      'https://apps.apple.com/app/id6762673768';
    const googlePlay =
      this.config.get<string>('GOOGLE_PLAY_URL')?.trim() ||
      'https://play.google.com/store/apps/details?id=com.divehub.app';
    const site =
      this.config.get<string>('PUBLIC_SITE_URL')?.trim() ||
      'https://dive-hub.ru';

    const subject = `${app}: заявка принята — скоро свяжемся`;
    const text =
      `Здравствуйте!\n\n` +
      `Спасибо, что выбрали ${app}. ${claimLine}\n\n` +
      `Мы уже получили контакты и документы и передали заявку команде на проверку.\n\n` +
      `Что будет дальше:\n` +
      `1. Проверим документы и данные организации.\n` +
      `2. При необходимости уточним детали по телефону или email.\n` +
      `3. После одобрения откроем кабинет партнёра — можно вести бизнес прямо в приложении.\n\n` +
      `Обычно проверка занимает немного времени. Если появятся вопросы — просто ответьте на это письмо.\n\n` +
      `До встречи под водой,\n` +
      `команда ${app}\n` +
      `${site}\n` +
      `App Store: ${appStore}\n` +
      `Google Play: ${googlePlay}\n`;

    const html = `
<div style="font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;line-height:1.55;color:#0f172a;max-width:560px;margin:0 auto;padding:24px 8px;">
  <p style="font-size:15px;margin:0 0 16px;">Здравствуйте!</p>
  <p style="font-size:15px;margin:0 0 16px;">Спасибо, что выбрали <strong>${escapeHtml(app)}</strong>.
  ${escapeHtml(claimLine)}</p>
  <p style="font-size:15px;margin:0 0 16px;">Мы уже получили контакты и документы и передали заявку команде на проверку.</p>
  <p style="font-size:14px;font-weight:600;margin:0 0 8px;">Что будет дальше</p>
  <ol style="font-size:15px;margin:0 0 20px;padding-left:20px;">
    <li style="margin-bottom:6px;">Проверим документы и данные организации.</li>
    <li style="margin-bottom:6px;">При необходимости уточним детали по телефону или email.</li>
    <li style="margin-bottom:6px;">После одобрения откроем кабинет партнёра — можно вести бизнес прямо в приложении.</li>
  </ol>
  <p style="font-size:15px;margin:0 0 20px;">Обычно проверка занимает немного времени. Если появятся вопросы — просто ответьте на это письмо.</p>
  <p style="font-size:15px;margin:0 0 4px;">До встречи под водой,</p>
  <p style="font-size:15px;margin:0 0 20px;"><strong>команда ${escapeHtml(app)}</strong></p>
  <p style="font-size:13px;color:#64748b;margin:0;">
    <a href="${escapeHtml(site)}" style="color:#0ea5e9;text-decoration:none;">${escapeHtml(site)}</a><br/>
    <a href="${escapeHtml(appStore)}" style="color:#0ea5e9;text-decoration:none;">App Store</a>
    ·
    <a href="${escapeHtml(googlePlay)}" style="color:#0ea5e9;text-decoration:none;">Google Play</a>
  </p>
</div>`;

    const from =
      this.config.get<string>('SMTP_FROM')?.trim() ||
      this.config.get<string>('SMTP_USER')?.trim();
    const tx = this.transporter();
    if (!tx || !from) {
      this.logger.warn(
        `SMTP не настроен — partner application email не отправлен (${params.to})`,
      );
      return false;
    }
    try {
      await tx.sendMail({
        from,
        to: params.to,
        subject,
        text,
        html,
      });
      this.logger.log(`Partner application email sent to ${params.to}`);
      return true;
    } catch (e) {
      this.logger.error(
        `sendMail partner application failed for ${params.to}: ${
          e instanceof Error ? e.message : String(e)
        }${this.smtpFailureDetails(e)}`,
      );
      return false;
    }
  }
}

function escapeHtml(s: string): string {
  return s
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}
