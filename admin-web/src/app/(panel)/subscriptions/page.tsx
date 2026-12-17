import { PanelPageIntro } from "@/components/panel/PanelPageIntro";
import { BillingPlansClient } from "./BillingPlansClient";

export default function SubscriptionsPage() {
  return (
    <div className="space-y-3">
      <PanelPageIntro page="/subscriptions" />
      <BillingPlansClient />
    </div>
  );
}
