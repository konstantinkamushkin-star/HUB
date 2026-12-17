import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { DataJobsClient } from "./DataJobsClient";

export default function ImportExportPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/import-export" />
      <DataJobsClient />
    </div>
  );
}
