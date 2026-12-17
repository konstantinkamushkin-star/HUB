"use client";

import { PanelBusy, PanelText } from "@/components/panel/PanelBusy";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import {
  Component,
  type ErrorInfo,
  type ReactNode,
  useCallback,
  useEffect,
  useRef,
  useState,
} from "react";
import { apiGet, apiRequest } from "@/lib/api";
import { getStoredUser } from "@/lib/auth";
import {
  supportTicketsCopy,
  ticketCategoryLabel,
  ticketStatusLabel,
  type SupportTicketsCopy,
} from "@/lib/support-tickets-copy";

type TicketRow = {
  id: string;
  subject: string;
  body: string;
  status: string;
  priority: string;
  category?: string;
  conversationId?: string | null;
  reporterEmail?: string | null;
  reporterUserId?: string | null;
  resolutionNote?: string | null;
  createdAt?: string;
};

type SupportChatPayload = {
  conversationId: string | null;
  deepLink: string | null;
  reporterEmail: string | null;
  canChat: boolean;
  reason?: string;
};

type ThreadMsg = {
  id: string;
  senderId?: string;
  senderName?: string | null;
  content: string;
  createdAt: string;
};

function safeTicketRow(raw: unknown): TicketRow | null {
  if (!raw || typeof raw !== "object") return null;
  const o = raw as Record<string, unknown>;
  const id = o.id != null ? String(o.id) : "";
  if (!id) return null;
  return {
    id,
    subject: o.subject != null ? String(o.subject) : "—",
    body: o.body != null ? String(o.body) : "",
    status: o.status != null ? String(o.status) : "—",
    priority: o.priority != null ? String(o.priority) : "—",
    category: o.category != null ? String(o.category) : undefined,
    conversationId:
      o.conversationId == null ? null : String(o.conversationId),
    reporterEmail:
      o.reporterEmail == null ? null : String(o.reporterEmail),
    reporterUserId:
      o.reporterUserId == null ? null : String(o.reporterUserId),
    resolutionNote:
      o.resolutionNote == null ? null : String(o.resolutionNote),
    createdAt: o.createdAt != null ? String(o.createdAt) : undefined,
  };
}

function formatCreatedAt(iso: string | undefined, lang: string): string {
  if (!iso) return "—";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? "—" : d.toLocaleString(lang);
}

class SupportUiBoundary extends Component<
  { children: ReactNode; title: string; body: string },
  { err: Error | null }
> {
  constructor(props: { children: ReactNode; title: string; body: string }) {
    super(props);
    this.state = { err: null };
  }

  static getDerivedStateFromError(err: Error) {
    return { err };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error("SupportTicketsClient render error:", error, info.componentStack);
  }

  render() {
    if (this.state.err) {
      return (
        <div
          style={{
            backgroundColor: "#09090b",
            color: "#fca5a5",
            padding: 24,
            fontFamily: "system-ui, sans-serif",
            borderRadius: 8,
          }}
        >
          <p style={{ margin: "0 0 8px", fontWeight: 600 }}>{this.props.title}</p>
          <p style={{ margin: 0, fontSize: 14, color: "#a1a1aa" }}>{this.props.body}</p>
        </div>
      );
    }
    return this.props.children;
  }
}

export function SupportTicketsClient() {
  const { lang } = usePublicLocale();
  const copy: SupportTicketsCopy = supportTicketsCopy(lang);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [rows, setRows] = useState<TicketRow[]>([]);

  const [ticket, setTicket] = useState<TicketRow | null>(null);
  const [statusDraft, setStatusDraft] = useState("open");
  const [noteDraft, setNoteDraft] = useState("");
  const [saveBusy, setSaveBusy] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);

  const [chatInfo, setChatInfo] = useState<SupportChatPayload | null>(null);
  const [chatLoading, setChatLoading] = useState(false);
  const [chatError, setChatError] = useState<string | null>(null);
  const [threadMessages, setThreadMessages] = useState<ThreadMsg[]>([]);
  const [threadMsgLoading, setThreadMsgLoading] = useState(false);
  const [threadMsgError, setThreadMsgError] = useState<string | null>(null);
  const [draft, setDraft] = useState("");
  const [sendBusy, setSendBusy] = useState(false);
  const [copied, setCopied] = useState(false);
  const threadEndRef = useRef<HTMLDivElement>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await apiGet<{ items?: unknown[] }>(
        "/admin/support/tickets?limit=100",
      );
      if (!res.ok) {
        setError(res.errorMessage ?? copy.loadError);
        setRows([]);
        return;
      }
      const rawItems =
        res.data && typeof res.data === "object" && Array.isArray(res.data.items)
          ? res.data.items
          : [];
      const items: TicketRow[] = [];
      for (const r of rawItems) {
        const row = safeTicketRow(r);
        if (row) items.push(row);
      }
      setRows(items);
    } catch (e) {
      setError(e instanceof Error ? e.message : copy.unknownError);
      setRows([]);
    } finally {
      setLoading(false);
    }
  }, [copy]);

  useEffect(() => {
    void load();
  }, [load]);

  const loadThreadMessages = useCallback(async (conversationId: string) => {
    setThreadMsgLoading(true);
    setThreadMsgError(null);
    const res = await apiGet<{ messages?: ThreadMsg[] }>(
      `/chat/${conversationId}/messages?limit=80`,
    );
    setThreadMsgLoading(false);
    if (!res.ok) {
      setThreadMsgError(res.errorMessage ?? copy.messagesError);
      setThreadMessages([]);
      return;
    }
    const raw = res.data;
    const list =
      raw && typeof raw === "object" && Array.isArray(raw.messages)
        ? raw.messages
        : [];
    setThreadMessages(list);
  }, [copy]);

  useEffect(() => {
    if (!threadMessages.length) return;
    threadEndRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [threadMessages]);

  const openTicket = async (row: TicketRow) => {
    setTicket(row);
    setStatusDraft(row.status || "open");
    setNoteDraft(row.resolutionNote ?? "");
    setSaveError(null);
    setChatInfo(null);
    setChatError(null);
    setThreadMessages([]);
    setThreadMsgError(null);
    setDraft("");
    setCopied(false);
    setChatLoading(true);

    const res = await apiGet<{ success?: boolean; data?: SupportChatPayload }>(
      `/admin/support/tickets/${encodeURIComponent(row.id)}/support-chat`,
    );
    setChatLoading(false);
    if (!res.ok) {
      setChatError(res.errorMessage ?? copy.openError);
      return;
    }
    const body = res.data;
    const payload =
      body && typeof body === "object" && body.data && typeof body.data === "object"
        ? body.data
        : null;
    if (!payload) {
      setChatError(copy.emptyServer);
      return;
    }
    setChatInfo(payload);
    if (payload.conversationId) {
      setRows((prev) =>
        prev.map((r) =>
          r.id === row.id
            ? { ...r, conversationId: payload.conversationId }
            : r,
        ),
      );
      setTicket((t) =>
        t && t.id === row.id
          ? { ...t, conversationId: payload.conversationId }
          : t,
      );
      await loadThreadMessages(payload.conversationId);
    }
  };

  const closeTicket = () => {
    setTicket(null);
    setChatInfo(null);
    setDraft("");
  };

  const saveTicketMeta = async () => {
    if (!ticket) return;
    setSaveBusy(true);
    setSaveError(null);
    const res = await apiRequest<TicketRow>(
      `/admin/support/tickets/${encodeURIComponent(ticket.id)}`,
      {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          status: statusDraft,
          resolutionNote: noteDraft.trim() || null,
        }),
      },
    );
    setSaveBusy(false);
    if (!res.ok) {
      setSaveError(res.errorMessage ?? copy.saveError);
      return;
    }
    const updated = safeTicketRow(res.data) ?? {
      ...ticket,
      status: statusDraft,
      resolutionNote: noteDraft.trim() || null,
    };
    setTicket(updated);
    setRows((prev) => prev.map((r) => (r.id === updated.id ? { ...r, ...updated } : r)));
  };

  const sendThreadMessage = async () => {
    const cid = chatInfo?.conversationId;
    const text = draft.trim();
    if (!cid || !text) return;
    setSendBusy(true);
    setThreadMsgError(null);
    const res = await apiRequest<ThreadMsg>("/chat/messages", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        conversationId: cid,
        content: text,
        messageType: "text",
      }),
    });
    setSendBusy(false);
    if (!res.ok) {
      setThreadMsgError(res.errorMessage ?? copy.sendError);
      return;
    }
    setDraft("");
    if (res.data && typeof res.data === "object" && "id" in res.data) {
      setThreadMessages((prev) => [...prev, res.data as ThreadMsg]);
    } else {
      await loadThreadMessages(cid);
    }
  };

  const copyDeepLink = async (link: string) => {
    try {
      await navigator.clipboard.writeText(link);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      setChatError(copy.copyFailed);
    }
  };

  return (
    <SupportUiBoundary title={copy.renderErrorTitle} body={copy.renderErrorBody}>
      <div
        className="space-y-4"
        style={{
          minHeight: 120,
          backgroundColor: "#09090b",
          color: "#e4e4e7",
        }}
      >
        <div>
        <h1 className="text-xl font-semibold text-white">{copy.title}</h1>
        <p className="mt-1 max-w-3xl text-sm text-zinc-400">{copy.intro}</p>
        </div>

        {error ? (
          <p className="text-sm text-red-400">{error}</p>
        ) : null}

        <div className="overflow-x-auto rounded-lg border border-zinc-800">
          <table className="w-full min-w-[720px] text-left text-sm">
            <thead className="border-b border-zinc-800 bg-zinc-900/80 text-xs uppercase text-zinc-500">
              <tr>
                <th className="px-3 py-2 font-medium">{copy.subject}</th>
                <th className="px-3 py-2 font-medium">{copy.category}</th>
                <th className="px-3 py-2 font-medium">{copy.status}</th>
                <th className="px-3 py-2 font-medium">{copy.chat}</th>
                <th className="px-3 py-2 font-medium">{copy.email}</th>
                <th className="px-3 py-2 font-medium">{copy.created}</th>
                <th className="px-3 py-2 font-medium"> </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-zinc-800">
              {loading ? (
                <tr>
                  <td colSpan={7} className="px-3 py-6 text-zinc-500">
                    <PanelBusy />
                  </td>
                </tr>
              ) : rows.length === 0 ? (
                <tr>
                  <td colSpan={7} className="px-3 py-6 text-zinc-500">
                    {copy.noTickets}
                  </td>
                </tr>
              ) : (
                rows.map((t) => (
                  <tr key={t.id} className="hover:bg-zinc-900/40">
                    <td className="max-w-xs px-3 py-2 text-zinc-200">
                      <span className="line-clamp-2 font-medium">{t.subject}</span>
                      <p className="mt-1 line-clamp-2 font-mono text-[11px] text-zinc-500">
                        {t.id.slice(0, 8)}
                      </p>
                    </td>
                    <td className="whitespace-nowrap px-3 py-2 text-zinc-300">
                      {t.category ? ticketCategoryLabel(copy, t.category) : "—"}
                    </td>
                    <td className="whitespace-nowrap px-3 py-2 text-zinc-300">
                      {ticketStatusLabel(copy, t.status)}
                    </td>
                    <td className="px-3 py-2 font-mono text-xs text-zinc-400">
                      {t.conversationId ? (
                        <span className="text-emerald-400/90">{copy.hasChat}</span>
                      ) : (
                        "—"
                      )}
                    </td>
                    <td className="max-w-[140px] truncate px-3 py-2 text-zinc-400">
                      {t.reporterEmail ?? "—"}
                    </td>
                    <td className="whitespace-nowrap px-3 py-2 text-zinc-500">
                      {formatCreatedAt(t.createdAt, lang)}
                    </td>
                    <td className="px-3 py-2">
                      <button
                        type="button"
                        className="rounded-lg bg-sky-600 px-2.5 py-1.5 text-xs font-medium text-white hover:bg-sky-500"
                        onClick={() => void openTicket(t)}
                      >
                        {copy.reply}
                      </button>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      {ticket ? (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4">
          <div className="flex max-h-[92vh] w-full max-w-2xl flex-col overflow-hidden rounded-2xl border border-zinc-600/50 bg-zinc-950 shadow-2xl">
            <div className="shrink-0 border-b border-zinc-800 p-5 pb-3">
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0">
                  <h2 className="text-lg font-semibold text-white">
                    {ticket.subject}
                  </h2>
                  <p className="mt-1 font-mono text-[11px] text-zinc-500">
                    {ticket.id.slice(0, 8)}
                  </p>
                </div>
                <button
                  type="button"
                  className="shrink-0 rounded-lg px-2 py-1 text-sm text-zinc-400 hover:bg-zinc-800 hover:text-zinc-200"
                  onClick={closeTicket}
                >
                  {copy.close}
                </button>
              </div>
            </div>

            <div className="min-h-0 flex-1 space-y-4 overflow-y-auto px-5 py-4">
              <div className="rounded-xl border border-zinc-800 bg-zinc-900/40 px-4 py-3">
                <p className="text-xs font-medium uppercase tracking-wide text-zinc-500">
                  {copy.ticketBody}
                </p>
                <p className="mt-1 whitespace-pre-wrap text-sm text-zinc-200">
                  {ticket.body || "—"}
                </p>
              </div>

              <div className="flex flex-wrap items-end gap-3">
                <label className="text-sm text-zinc-400">
                  {copy.status}
                  <select
                    className="mt-1 block rounded-lg border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm text-zinc-100"
                    value={statusDraft}
                    onChange={(e) => setStatusDraft(e.target.value)}
                  >
                    <option value="open">{copy.statusOpen}</option>
                    <option value="pending">{copy.statusPending}</option>
                    <option value="in_progress">{copy.statusProgress}</option>
                    <option value="resolved">{copy.statusResolved}</option>
                    <option value="closed">{copy.statusClosed}</option>
                  </select>
                </label>
                <label className="min-w-[200px] flex-1 text-sm text-zinc-400">
                  {copy.note}
                  <input
                    className="mt-1 w-full rounded-lg border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm text-zinc-100"
                    value={noteDraft}
                    onChange={(e) => setNoteDraft(e.target.value)}
                    placeholder={copy.notePlaceholder}
                  />
                </label>
                <button
                  type="button"
                  disabled={saveBusy}
                  className="rounded-lg border border-zinc-600 px-3 py-2 text-sm text-zinc-200 hover:bg-zinc-800 disabled:opacity-50"
                  onClick={() => void saveTicketMeta()}
                >
                  {saveBusy ? "…" : <PanelText name="save" />}
                </button>
              </div>
              {saveError ? (
                <p className="text-sm text-red-400">{saveError}</p>
              ) : null}

              {ticket.reporterEmail ? (
                <p className="text-sm">
                  <span className="text-zinc-500">{copy.email}: </span>
                  <a
                    href={`mailto:${encodeURIComponent(ticket.reporterEmail)}?subject=${encodeURIComponent(`Re: ${ticket.subject}`)}`}
                    className="text-sky-400 underline decoration-sky-500/30 underline-offset-2 hover:text-sky-300"
                  >
                    {ticket.reporterEmail}
                  </a>
                </p>
              ) : null}

              <div className="border-t border-zinc-800 pt-4">
                <h3 className="text-sm font-medium text-zinc-200">
                  {copy.chatReply}
                </h3>
                {chatLoading ? (
                  <p className="mt-2 text-sm text-zinc-500">{copy.preparing}</p>
                ) : null}
                {chatError ? (
                  <p className="mt-2 text-sm text-red-400">{chatError}</p>
                ) : null}
                {chatInfo && !chatLoading ? (
                  <div className="mt-3 space-y-3">
                    {!chatInfo.canChat ? (
                      <p className="rounded-lg border border-amber-800/50 bg-amber-950/30 px-3 py-2 text-sm text-amber-200/90">
                        {chatInfo.reason ??
                          copy.chatUnavailable}
                      </p>
                    ) : (
                      <>
                        {chatInfo.deepLink ? (
                          <details className="rounded-lg border border-zinc-800 bg-zinc-900/40 text-sm">
                            <summary className="cursor-pointer px-3 py-2 text-zinc-400">
                              {copy.appLink}
                            </summary>
                            <div className="border-t border-zinc-800 px-3 py-2">
                              <div className="flex gap-2">
                                <input
                                  readOnly
                                  className="min-w-0 flex-1 rounded border border-zinc-700 bg-zinc-950 px-2 py-1.5 font-mono text-xs text-zinc-300"
                                  value={chatInfo.deepLink}
                                />
                                <button
                                  type="button"
                                  className="shrink-0 rounded bg-zinc-800 px-2 py-1 text-xs text-zinc-200 hover:bg-zinc-700"
                                  onClick={() => void copyDeepLink(chatInfo.deepLink!)}
                                >
                                  {copied ? "✓" : copy.copy}
                                </button>
                              </div>
                            </div>
                          </details>
                        ) : null}
                        {threadMsgLoading ? (
                          <p className="text-sm text-zinc-500">{copy.loadingMessages}</p>
                        ) : null}
                        {threadMsgError ? (
                          <p className="text-sm text-red-400">{threadMsgError}</p>
                        ) : null}
                        <div className="max-h-64 space-y-2 overflow-y-auto rounded-lg border border-zinc-800 bg-zinc-900/50 p-3">
                          {threadMessages.length === 0 && !threadMsgLoading ? (
                            <p className="text-center text-sm text-zinc-500">
                              {copy.noMessages}
                            </p>
                          ) : null}
                          {threadMessages.map((m) => {
                            const me = getStoredUser()?.id === m.senderId;
                            return (
                              <div
                                key={m.id}
                                className={`flex flex-col gap-0.5 rounded-lg px-3 py-2 text-sm ${
                                  me
                                    ? "ml-8 bg-sky-950/50 text-zinc-100"
                                    : "mr-8 bg-zinc-800/80 text-zinc-200"
                                }`}
                              >
                                <div className="flex items-baseline justify-between gap-2">
                                  <span className="font-medium text-zinc-300">
                                    {m.senderName ?? copy.participant}
                                  </span>
                                  <span className="shrink-0 text-[10px] text-zinc-500">
                                    {new Date(m.createdAt).toLocaleString(lang, {
                                      day: "2-digit",
                                      month: "2-digit",
                                      hour: "2-digit",
                                      minute: "2-digit",
                                    })}
                                  </span>
                                </div>
                                <p className="whitespace-pre-wrap break-words leading-relaxed">
                                  {m.content}
                                </p>
                              </div>
                            );
                          })}
                          <div ref={threadEndRef} />
                        </div>
                        <div className="flex gap-2">
                          <textarea
                            className="min-h-[44px] flex-1 resize-none rounded-lg border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm text-zinc-100 placeholder:text-zinc-600"
                            placeholder={copy.messagePlaceholder}
                            rows={2}
                            value={draft}
                            onChange={(e) => setDraft(e.target.value)}
                            onKeyDown={(e) => {
                              if (e.key === "Enter" && !e.shiftKey) {
                                e.preventDefault();
                                void sendThreadMessage();
                              }
                            }}
                          />
                          <button
                            type="button"
                            disabled={sendBusy || !draft.trim()}
                            className="shrink-0 self-end rounded-lg bg-sky-600 px-4 py-2 text-sm font-medium text-white hover:bg-sky-500 disabled:opacity-50"
                            onClick={() => void sendThreadMessage()}
                          >
                            {sendBusy ? "…" : copy.send}
                          </button>
                        </div>
                      </>
                    )}
                  </div>
                ) : null}
              </div>
            </div>
          </div>
        </div>
      ) : null}
    </SupportUiBoundary>
  );
}
