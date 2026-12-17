import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { UsersClient } from "./UsersClient";

export default function UsersPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/users" />
      <UsersClient />
    </div>
  );
}