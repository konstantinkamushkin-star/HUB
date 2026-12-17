"use client";

import { PanelBusy, PanelText } from "@/components/panel/PanelBusy";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useRef, useState } from "react";
import { apiGet, apiRequest } from "@/lib/api";
import { getStoredUser } from "@/lib/auth";
import { adminToolsCopy } from "@/lib/admin-tools-copy";

type ChatRow = {
  conversationId: string;
  customerUserId: string | null;
  customerName: string | null;
  customerEmail: string | null;
  lastMessagePreview: string | null;
  lastMessageAt: string | null;
  updatedAt: string;
  topicId: string | null;
};

type OpenChatPayload = {
  conversationId: string;
  deepLink: string;
  customerName: string | null;
  customerEmail: string | null;
};

type ThreadMsg = {
  id: string;
  senderId?: string;
  senderName?: string | null;
  content: string;
  createdAt: string;
};

function formatWhen(iso: string | null | undefined, lang: string): string {
  if (!iso) return "—";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? "—" : d.toLocaleString(lang);
}

export function SupportChatsInbox() {
  const { lang } = usePublicLocale();
  const t = adminToolsCopy(lang);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [rows, setRows] = useState<ChatRow[]>([]);

  const [active, setActive] = useState<ChatRow | null>(null);
  const [chatInfo, setChatInfo] = useState<OpenChatPayload | null>(null);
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
    const res = await apiGet<{ success?: boolean; items?: ChatRow[] }>(
      "/admin/support/chats?limit=100",
    );
    setLoading(false);
    if (!res.ok) {
      setError(res.errorMessage ?? t.loadChatsError);
      setRows([]);
      return;
    }
    const items =
      res.data && typeof res.data === "object" && Array.isArray(res.data.items)
        ? res.data.items
        : [];
    setRows(items);
  }, [t]);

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
      setThreadMsgError(res.errorMessage ?? t.messagesError);
      setThreadMessages([]);
      return;
    }
    const raw = res.data;
    const list =
      raw && typeof raw === "object" && Array.isArray(raw.messages)
        ? raw.messages
        : [];
    setThreadMessages(list);
  }, [t]);

  useEffect(() => {
    if (!threadMessages.length) return;
    threadEndRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [threadMessages]);

  const openChat = async (row: ChatRow) => {
    setActive(row);
    setChatInfo(null);
    setChatError(null);
    setThreadMessages([]);
    setThreadMsgError(null);
    setDraft("");
    setCopied(false);
    setChatLoading(true);

    const res = await apiGet<{ success?: boolean; data?: OpenChatPayload }>(
      `/admin/support/chats/${encodeURIComponent(row.conversationId)}`,
    );
    setChatLoading(false);
    if (!res.ok) {
      setChatError(res.errorMessage ?? t.openError);
      return;
    }
    const body = res.data;
    const payload =
      body && typeof body === "object" && body.data && typeof body.data === "object"
        ? body.data
        : null;
    if (!payload?.conversationId) {
      setChatError(t.emptyServer);
      return;
    }
    setChatInfo(payload);
    await loadThreadMessages(payload.conversationId);
  };

  const closeChat = () => {
    setActive(null);
    setChatInfo(null);
    setDraft("");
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
      setThreadMsgError(res.errorMessage ?? t.sendError);
      return;
    }
    setDraft("");
    if (res.data && typeof res.data === "object" && "id" in res.data) {
      setThreadMessages((prev) => [...prev, res.data as ThreadMsg]);
    } else {
      await loadThreadMessages(cid);
    }
    void load();
  };

  const copyDeepLink = async (link: string) => {
    try {
      await navigator.clipboard.writeText(link);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      setChatError(t.copyFailed);
    }
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-white">{t.chatsTitle}</h2>
          <p className="mt-1 max-w-3xl text-sm text-zinc-400">{t.chatsIntro}</p>
        </div>
        <button
          type="button"
          className="rounded-lg border border-zinc-600 px-3 py-2 text-sm text-zinc-200 hover:bg-zinc-800"
          onClick={() => void load()}
        >
          <PanelText name="refresh" />
        </button>
      </div>

      {error ? <p className="text-sm text-red-400">{error}</p> : null}

      <div className="overflow-x-auto rounded-lg border border-zinc-800">
        <table className="w-full min-w-[640px] text-left text-sm">
          <thead className="border-b border-zinc-800 bg-zinc-900/80 text-xs uppercase text-zinc-500">
            <tr>
              <th className="px-3 py-2 font-medium">{t.user}</th>
              <th className="px-3 py-2 font-medium">{t.lastMessage}</th>
              <th className="px-3 py-2 font-medium">{t.updated}</th>
              <th className="px-3 py-2 font-medium"> </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-zinc-800">
            {loading ? (
              <tr>
                <td colSpan={4} className="px-3 py-6 text-zinc-500">
                  <PanelBusy />
                </td>
              </tr>
            ) : rows.length === 0 ? (
              <tr>
                <td colSpan={4} className="px-3 py-6 text-zinc-500">
                  {t.noChats}
                </td>
              </tr>
            ) : (
              rows.map((r) => (
                <tr key={r.conversationId} className="hover:bg-zinc-900/40">
                  <td className="max-w-[200px] px-3 py-2">
                    <span className="font-medium text-zinc-200">
                      {r.customerName ?? t.user}
                    </span>
                    {r.customerEmail ? (
                      <p className="mt-0.5 truncate text-xs text-zinc-500">
                        {r.customerEmail}
                      </p>
                    ) : null}
                  </td>
                  <td className="max-w-sm px-3 py-2 text-zinc-300">
                    <span className="line-clamp-2">
                      {r.lastMessagePreview ?? "—"}
                    </span>
                  </td>
                  <td className="whitespace-nowrap px-3 py-2 text-zinc-500">
                    {formatWhen(r.lastMessageAt ?? r.updatedAt, lang)}
                  </td>
                  <td className="px-3 py-2">
                    <button
                      type="button"
                      className="rounded-lg bg-sky-600 px-2.5 py-1.5 text-xs font-medium text-white hover:bg-sky-500"
                      onClick={() => void openChat(r)}
                    >
                      {t.reply}
                    </button>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>

      {active ? (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4">
          <div className="flex max-h-[92vh] w-full max-w-2xl flex-col overflow-hidden rounded-2xl border border-zinc-600/50 bg-zinc-950 shadow-2xl">
            <div className="shrink-0 border-b border-zinc-800 p-5 pb-3">
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0">
                  <h3 className="text-lg font-semibold text-white">
                    {chatInfo?.customerName ??
                      active.customerName ??
                      t.chatFallback}
                  </h3>
                  {(chatInfo?.customerEmail ?? active.customerEmail) ? (
                    <a
                      href={`mailto:${encodeURIComponent(
                        (chatInfo?.customerEmail ?? active.customerEmail)!,
                      )}`}
                      className="mt-1 inline-block text-sm text-sky-400 hover:text-sky-300"
                    >
                      {chatInfo?.customerEmail ?? active.customerEmail}
                    </a>
                  ) : null}
                </div>
                <button
                  type="button"
                  className="shrink-0 rounded-lg px-2 py-1 text-sm text-zinc-400 hover:bg-zinc-800 hover:text-zinc-200"
                  onClick={closeChat}
                >
                  {t.close}
                </button>
              </div>
            </div>

            <div className="min-h-0 flex-1 space-y-3 overflow-y-auto px-5 py-4">
              {chatLoading ? (
                <p className="text-sm text-zinc-500">{t.preparing}</p>
              ) : null}
              {chatError ? (
                <p className="text-sm text-red-400">{chatError}</p>
              ) : null}
              {chatInfo && !chatLoading ? (
                <>
                  <details className="rounded-lg border border-zinc-800 bg-zinc-900/40 text-sm">
                    <summary className="cursor-pointer px-3 py-2 text-zinc-400">
                      {t.appLink}
                    </summary>
                    <div className="flex gap-2 border-t border-zinc-800 px-3 py-2">
                      <input
                        readOnly
                        className="min-w-0 flex-1 rounded border border-zinc-700 bg-zinc-950 px-2 py-1.5 font-mono text-xs text-zinc-300"
                        value={chatInfo.deepLink}
                      />
                      <button
                        type="button"
                        className="shrink-0 rounded bg-zinc-800 px-2 py-1 text-xs text-zinc-200 hover:bg-zinc-700"
                        onClick={() => void copyDeepLink(chatInfo.deepLink)}
                      >
                        {copied ? "✓" : t.copy}
                      </button>
                    </div>
                  </details>

                  {threadMsgLoading ? (
                    <p className="text-sm text-zinc-500">{t.loadingMessages}</p>
                  ) : null}
                  {threadMsgError ? (
                    <p className="text-sm text-red-400">{threadMsgError}</p>
                  ) : null}

                  <div className="max-h-72 space-y-2 overflow-y-auto rounded-lg border border-zinc-800 bg-zinc-900/50 p-3">
                    {threadMessages.length === 0 && !threadMsgLoading ? (
                      <p className="text-center text-sm text-zinc-500">
                        {t.noMessages}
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
                              {m.senderName ?? t.participant}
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
                      placeholder={t.replyPlaceholder}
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
                      {sendBusy ? "…" : t.send}
                    </button>
                  </div>
                </>
              ) : null}
            </div>
          </div>
        </div>
      ) : null}
    </div>
  );
}
