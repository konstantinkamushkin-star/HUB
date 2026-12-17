import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { RegistryBrowseClient } from "@/components/panel/RegistryBrowseClient";

export default function DiveCentersPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/dive-centers" />
      <RegistryBrowseClient listPath="/admin/registry/dive-centers?limit=50" />
    </div>
  );
}
