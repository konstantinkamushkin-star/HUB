import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { FeatureFlagsClient } from "./FeatureFlagsClient";

export default function FeatureFlagsPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/feature-flags" />
      <FeatureFlagsClient />
    </div>
  );
}
