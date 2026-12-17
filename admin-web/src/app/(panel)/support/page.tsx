import { PanelBusy } from "@/components/panel/PanelBusy";
import { Suspense } from "react";
import { SupportChatsInbox } from "./SupportChatsInbox";
import { SupportTicketsClient } from "./SupportTicketsClient";

export const dynamic = "force-dynamic";

export default function SupportPage() {
  return (
    <Suspense
      fallback={
        <div
          style={{
            minHeight: "40vh",
            backgroundColor: "#09090b",
            color: "#a1a1aa",
            fontFamily: "system-ui, sans-serif",
            padding: 24,
          }}
        >
          <PanelBusy />
        </div>
      }
    >
      <div className="space-y-10" style={{ backgroundColor: "#09090b" }}>
        <SupportChatsInbox />
        <SupportTicketsClient />
      </div>
    </Suspense>
  );
}
