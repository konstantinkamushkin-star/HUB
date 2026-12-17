import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { IntegrationsClient } from "./IntegrationsClient";

export default function IntegrationsPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/integrations" />
      <IntegrationsClient />
    </div>
  );
}
