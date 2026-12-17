import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { NotificationsClient } from "./NotificationsClient";

export default function NotificationsPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/notifications" />
      <NotificationsClient />
    </div>
  );
}
