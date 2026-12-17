import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { RegistryBrowseClient } from "@/components/panel/RegistryBrowseClient";

export default function ShopsPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/shops" />
      <RegistryBrowseClient listPath="/admin/registry/shops?limit=50" />
    </div>
  );
}
