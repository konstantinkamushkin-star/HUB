"use client";

import { PanelBusy } from "@/components/panel/PanelBusy";

import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { panelRestCopy } from "@/lib/panel-rest-copy";
import { apiGet } from "@/lib/api";

type AuditRow = {
  id?: string;
  adminId?: string | null;
  adminName?: string | null;
  action?: string | null;
  targetType?: string | null;
  targetId?: string | null;
  targetName?: string | null;
  reason?: string | null;
  createdAt?: string;
  meta?: Record<string, unknown> | null;
};

type UserHit = {
  id: string;
  email?: string | null;
  firstName?: string | null;
  lastName?: string | null;
};

const USER_ID =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

const AUDIT_ACTIONS = [
  "admin.user.status.update",
  "admin.user.role.update",
  "admin.user.subscription.update",
  "admin.cms_page.create",
  "admin.cms_page.update",
  "admin.cms_page.delete",
  "admin.system_setting.upsert",
  "admin.integration.upsert",
  "admin.integration.patch",
  "admin.integration.delete",
  "admin.feature_flag.upsert",
  "admin.support_ticket.create",
  "admin.support_ticket.update",
  "admin.support_ticket.link_chat",
  "support_ticket.user_create",
  "admin.compliance_request.create",
  "admin.compliance_request.update",
  "admin.merge.users",
  "admin.merge.dive_centers",
  "admin.merge.dive_sites",
  "admin.verification_request.create",
  "admin.verification_request.update",
  "admin.marine_species.create",
  "admin.marine_species.update",
  "admin.marine_species.delete",
  "admin.subscription_plan.create",
  "admin.subscription_plan.update",
  "admin.subscription_plan.delete",
  "admin.notification_campaign.create",
  "admin.report.status.update",
  "admin.post.hide",
  "admin.post.restore",
  "admin.comment.hide",
  "admin.comment.restore",
  "admin.dive_log.hide",
  "admin.dive_log.restore",
  "admin.center.verify",
  "admin.center.reject",
  "user.gdpr.export_data",
  "user.gdpr.delete_account",
] as const;

function auditActionLabel(
  action: string,
  words: Record<string, string>,
  targets: Record<string, string>,
): string {
  return action
    .split(".")
    .filter((part) => part !== "admin")
    .map((part) => words[part] ?? targets[part] ?? part)
    .join(" · ");
}

function formatStamp(raw: string | undefined, lang: string): string {
  if (!raw) return "—";
  const d = new Date(raw);
  return Number.isNaN(d.getTime()) ? "—" : d.toLocaleString(lang);
}

function personLabel(user: UserHit): string {
  const name = [user.firstName, user.lastName].filter(Boolean).join(" ").trim();
  return name || user.email?.trim() || "—";
}

export function AuditLogsClient() {
  const { lang } = usePublicLocale();
  const t = panelRestCopy(lang);
  const [items, setItems] = useState<AuditRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [adminId, setAdminId] = useState("");
  const [adminQuery, setAdminQuery] = useState("");
  const [adminHits, setAdminHits] = useState<UserHit[]>([]);
  const [adminLabel, setAdminLabel] = useState("");
  const [action, setAction] = useState("");
  const [targetType, setTargetType] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    const qs = new URLSearchParams({ limit: "100" });
    if (adminId.trim()) qs.set("adminId", adminId.trim());
    if (action.trim()) qs.set("action", action.trim());
    if (targetType.trim()) qs.set("targetType", targetType.trim());
    const res = await apiGet<AuditRow[] | { items?: AuditRow[] }>(
      `/admin/audit-logs?${qs.toString()}`,
    );
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      setItems([]);
    } else {
      const data = res.data;
      setItems(
        Array.isArray(data) ? data : Array.isArray(data?.items) ? data.items : [],
      );
      setError(null);
    }
    setLoading(false);
  }, [adminId, action, targetType]);

  useEffect(() => {
    void load();
  }, [load]);

  async function resolveAdmin() {
    const raw = adminQuery.trim();
    if (!raw) {
      setAdminHits([]);
      setAdminLabel("");
      setAdminId("");
      return;
    }
    if (USER_ID.test(raw)) {
      setAdminHits([]);
      setAdminLabel("");
      setAdminId(raw);
      return;
    }
    if (adminLabel && raw === adminLabel && adminId) {
      void load();
      return;
    }
    const res = await apiGet<{ items?: UserHit[] }>(
      `/admin/users?query=${encodeURIComponent(raw)}&limit=20`,
    );
    if (!res.ok) {
      setAdminHits([]);
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    const found = res.data?.items ?? [];
    if (found.length === 1) {
      const label = personLabel(found[0]);
      setAdminQuery(label);
      setAdminLabel(label);
      setAdminHits([]);
      setAdminId(found[0].id);
      return;
    }
    setAdminHits(found);
    if (found.length === 0) setError(t.noPeople);
  }

  function pickAdmin(user: UserHit) {
    const label = personLabel(user);
    setAdminQuery(label);
    setAdminLabel(label);
    setAdminHits([]);
    setAdminId(user.id);
  }

  const field =
    "rounded border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100";

  return (
    <div className="space-y-4">
      <form
        className="flex flex-wrap gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          void resolveAdmin();
        }}
      >
        <input
          className={field}
          placeholder={t.personSearch}
          value={adminQuery}
          onChange={(e) => setAdminQuery(e.target.value)}
        />
        <select
          className={field}
          value={action}
          onChange={(e) => setAction(e.target.value)}
          aria-label={t.auditAction}
        >
          <option value="">{t.auditAnyAction}</option>
          {AUDIT_ACTIONS.map((code) => (
            <option key={code} value={code}>
              {auditActionLabel(code, t.actionWord, t.targetWord)}
            </option>
          ))}
        </select>
        <select
          className={field}
          value={targetType}
          onChange={(e) => setTargetType(e.target.value)}
          aria-label={t.auditTarget}
        >
          <option value="">{t.auditAnyTarget}</option>
          {Object.entries(t.targetWord).map(([code, label]) => (
            <option key={code} value={code}>
              {label}
            </option>
          ))}
        </select>
        <button
          type="submit"
          className="rounded bg-zinc-700 px-3 py-2 text-sm text-white hover:bg-zinc-600"
        >
          {t.filter}
        </button>
      </form>

      {adminHits.length > 1 ? (
        <div className="flex flex-wrap gap-2">
          {adminHits.map((person) => (
            <button
              key={person.id}
              type="button"
              onClick={() => pickAdmin(person)}
              className="rounded-full border border-zinc-700 px-3 py-1 text-sm text-zinc-100 hover:bg-zinc-800"
            >
              {personLabel(person)}
            </button>
          ))}
        </div>
      ) : null}

      {error ? (
        <p className="rounded border border-red-900/50 bg-red-950/30 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      ) : null}

      {loading ? (
        <PanelBusy />
      ) : (
        <ul className="space-y-2">
          {items.map((row, i) => (
            <li
              key={row.id ?? `${row.action}-${row.createdAt}-${i}`}
              className="rounded-lg border border-zinc-800 bg-zinc-900/40 px-3 py-2 text-sm text-zinc-200"
            >
              <p className="font-medium">
                {row.action
                  ? row.action
                      .split(".")
                      .filter((part) => part !== "admin")
                      .map((part) => t.actionWord[part] ?? t.targetWord[part] ?? part)
                      .join(" · ")
                  : "?"}
                {row.targetType ? (
                  <span className="text-zinc-400">
                    {" "}
                    · {t.targetWord[row.targetType] ?? row.targetType}
                    {row.targetName ? ` · ${row.targetName}` : ""}
                  </span>
                ) : null}
              </p>
              <p className="mt-1 text-xs text-zinc-500">
                {formatStamp(row.createdAt, lang)}
                {row.adminName ? ` · ${row.adminName}` : ""}
                {row.reason ? ` · ${row.reason}` : ""}
              </p>
            </li>
          ))}
          {items.length === 0 ? (
            <li className="text-sm text-zinc-500">{t.noRecords}</li>
          ) : null}
        </ul>
      )}
    </div>
  );
}
