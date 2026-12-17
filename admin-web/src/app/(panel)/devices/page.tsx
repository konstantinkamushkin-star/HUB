import { PanelBusy } from "@/components/panel/PanelBusy";
import { Suspense } from "react";
import { DeviceSessionsClient } from "./DeviceSessionsClient";

export default function DevicesPage() {
  return (
    <Suspense fallback={<PanelBusy className="text-zinc-400" />}>
      <DeviceSessionsClient />
    </Suspense>
  );
}
