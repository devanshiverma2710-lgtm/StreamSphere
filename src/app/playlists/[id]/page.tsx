import type { Metadata } from "next";
import { Suspense } from "react";
import { PlaylistDetailView } from "@/components/playlists/PlaylistDetailView";
import { VideoCardSkeleton } from "@/components/video/VideoCard";
import { INITIAL_USER_LIBRARY_STATE } from "@/data/mockUserLibrary";
import { MOCK_VIDEOS } from "@/data/mockVideos";

export function generateStaticParams() {
  return INITIAL_USER_LIBRARY_STATE.playlists.map((playlist) => ({
    id: playlist.id,
  }));
}

export const metadata: Metadata = {
  title: "Playlist",
  description: "View and manage videos inside your StreamSphere playlist.",
};

function PlaylistDetailSkeleton() {
  return (
    <div aria-busy="true" className="flex flex-col gap-6 animate-pulse">
      <div className="h-36 w-full rounded-2xl bg-surface-card" />
      <div className="grid grid-cols-1 gap-x-5 gap-y-8 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
        {Array.from({ length: 4 }, (_, index) => (
          <VideoCardSkeleton key={index} />
        ))}
      </div>
    </div>
  );
}

async function PlaylistDetailLoader({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return <PlaylistDetailView playlistId={id} allVideos={MOCK_VIDEOS} />;
}

export default function PlaylistDetailPage({
  params,
}: PageProps<"/playlists/[id]">) {
  return (
    <Suspense fallback={<PlaylistDetailSkeleton />}>
      <PlaylistDetailLoader params={params} />
    </Suspense>
  );
}
