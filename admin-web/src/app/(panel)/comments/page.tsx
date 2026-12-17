import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { RegistryModerationClient } from "@/components/panel/RegistryModerationClient";

export default function CommentsPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/comments" />
      <RegistryModerationClient
        listPath="/admin/registry/comments?limit=50"
        moderationKind="comments"
        titleField="content"
      />
    </div>
  );
}
