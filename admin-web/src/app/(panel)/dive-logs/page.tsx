import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { RegistryModerationClient } from "@/components/panel/RegistryModerationClient";

export default function DiveLogsPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/dive-logs" />
      <RegistryModerationClient
        listPath="/admin/registry/dive-logs?limit=50"
        moderationKind="dive-logs"
        titleField="notes"
      />
    </div>
  );
}
