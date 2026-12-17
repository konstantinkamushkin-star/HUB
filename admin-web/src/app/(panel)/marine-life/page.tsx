import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { MarineLifeClient } from "./MarineLifeClient";

export default function MarineLifePage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/marine-life" />
      <MarineLifeClient />
    </div>
  );
}
