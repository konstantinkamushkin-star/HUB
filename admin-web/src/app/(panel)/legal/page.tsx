import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { ComplianceClient } from "./ComplianceClient";

export default function LegalPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/legal" />
      <ComplianceClient />
    </div>
  );
}
