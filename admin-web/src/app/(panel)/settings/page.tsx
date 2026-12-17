import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { SettingsClient } from "./SettingsClient";

export default function SettingsPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/settings" />
      <SettingsClient />
    </div>
  );
}
