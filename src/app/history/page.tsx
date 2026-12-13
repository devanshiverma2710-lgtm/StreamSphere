import type { Metadata } from "next";
import { HistoryView } from "@/components/history/HistoryView";
import { MOCK_VIDEOS } from "@/data/mockVideos";

export const metadata: Metadata = {
  title: "Watch History",
  description: "Review and manage your recently watched videos on StreamSphere.",
};

export default function HistoryPage() {
  return <HistoryView videos={MOCK_VIDEOS} />;
}
