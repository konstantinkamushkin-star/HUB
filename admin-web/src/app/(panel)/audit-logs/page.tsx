import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { AuditLogsClient } from "./AuditLogsClient";

export default function AuditLogsPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/audit-logs" />
      <AuditLogsClient />
    </div>
  );
}
