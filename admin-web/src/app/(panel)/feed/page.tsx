import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { FeedModerationClient } from "./FeedModerationClient";

export default function FeedPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/feed" />
      <FeedModerationClient />
    </div>
  );
}
