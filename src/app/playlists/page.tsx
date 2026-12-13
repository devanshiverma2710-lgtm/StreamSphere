import type { Metadata } from "next";
import { PlaylistsView } from "@/components/playlists/PlaylistsView";
import { MOCK_VIDEOS } from "@/data/mockVideos";

export const metadata: Metadata = {
  title: "Playlists",
  description: "Create and organize your StreamSphere video playlists.",
};

export default function PlaylistsPage() {
  return <PlaylistsView videos={MOCK_VIDEOS} />;
}
