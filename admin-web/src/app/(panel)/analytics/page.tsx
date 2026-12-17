import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { AuthFailuresPanel } from "./AuthFailuresPanel";
import { AnalyticsSummaryClient } from "./AnalyticsSummaryClient";

export default function AnalyticsPage() {
  return (
    <div className="space-y-10">
      <PanelPageIntro page="/analytics" />
      <AuthFailuresPanel />
      <AnalyticsSummaryClient />
    </div>
  );
}
