import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { RegistryBrowseClient } from "@/components/panel/RegistryBrowseClient";

export default function DiveSitesPage() {
  return (
    <div className="space-y-4">
      <PanelPageIntro page="/dive-sites" />
      <RegistryBrowseClient listPath="/admin/registry/dive-sites?limit=50" />
    </div>
  );
}
