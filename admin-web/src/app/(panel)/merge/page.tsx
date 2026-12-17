import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { MergeClient } from "./MergeClient";

export default function MergePage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/merge" />
      <div className="max-w-3xl rounded-lg border border-rose-900/50 bg-rose-950/20 p-4">
        <MergeClient />
      </div>
    </div>
  );
}
