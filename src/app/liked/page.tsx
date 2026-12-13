import type { Metadata } from "next";
import { LikedVideosView } from "@/components/liked/LikedVideosView";
import { MOCK_VIDEOS } from "@/data/mockVideos";

export const metadata: Metadata = {
  title: "Liked Videos",
  description: "View and manage videos you liked on StreamSphere.",
};

export default function LikedVideosPage() {
  return <LikedVideosView videos={MOCK_VIDEOS} />;
}
