import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { CmsClient } from "./CmsClient";

export default function CmsPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/cms" />
      <CmsClient />
    </div>
  );
}
