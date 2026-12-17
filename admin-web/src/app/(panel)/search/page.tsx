import { Suspense } from "react";
import { PanelBusy } from "@/components/panel/PanelBusy";
import { SearchClient } from "./SearchClient";

export default function SearchPage() {
  return (
    <Suspense fallback={<PanelBusy className="text-sm text-zinc-400" />}>
      <SearchClient />
    </Suspense>
  );
}
