import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { RolesClient } from "./RolesClient";

export default function RolesPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/roles" />
      <RolesClient />
    </div>
  );
}
