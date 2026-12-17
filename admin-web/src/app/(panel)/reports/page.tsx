import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { ReportsClient } from "./ReportsClient";

export default function ReportsPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/reports" />
      <ReportsClient />
    </div>
  );
}
