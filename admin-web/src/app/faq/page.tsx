import type { Metadata } from "next";
import { FaqView } from "@/components/landing/FaqView";

export const metadata: Metadata = {
  title: "FAQ — DiveHub",
  description: "DiveHub FAQ: bookings, logbook, friends, and support.",
};

export default function FaqPage() {
  return <FaqView />;
}
