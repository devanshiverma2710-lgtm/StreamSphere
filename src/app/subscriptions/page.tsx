import type { Metadata } from "next";
import { SubscriptionsView } from "@/components/subscriptions/SubscriptionsView";
import { getUniqueChannels, MOCK_VIDEOS } from "@/data/mockVideos";

export const metadata: Metadata = {
  title: "Subscriptions",
  description: "Manage subscribed channels and watch their latest videos.",
};

export default function SubscriptionsPage() {
  const channels = getUniqueChannels(MOCK_VIDEOS);
  return <SubscriptionsView channels={channels} videos={MOCK_VIDEOS} />;
}
