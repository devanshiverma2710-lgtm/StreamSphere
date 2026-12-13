import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { Suspense } from "react";
import { CommentsSection } from "@/components/watch/CommentsSection";
import { RecommendedVideos } from "@/components/watch/RecommendedVideos";
import { VideoDetails } from "@/components/watch/VideoDetails";
import { VideoPlayer } from "@/components/watch/VideoPlayer";
import { WatchHistoryRecorder } from "@/components/watch/WatchHistoryRecorder";
import {
  getCommentsForVideo,
  getRecommendedVideos,
  getVideoById,
  MOCK_VIDEOS,
} from "@/data/mockVideos";

export function generateStaticParams() {
  return MOCK_VIDEOS.map((video) => ({
    id: video.id,
  }));
}

export async function generateMetadata({
  params,
}: PageProps<"/watch/[id]">): Promise<Metadata> {
  const { id } = await params;
  const video = getVideoById(id);

  if (!video) {
    return {
      title: "Video Not Found",
      description: "The requested video could not be found on StreamSphere.",
    };
  }

  return {
    title: video.title,
    description: `${video.channel.name} • ${video.viewsLabel} — ${video.description.slice(0, 140)}`,
  };
}

function WatchPageSkeleton() {
  return (
    <div
      aria-busy="true"
      aria-label="Loading video player"
      className="mx-auto grid max-w-[1440px] grid-cols-1 gap-8 animate-pulse lg:grid-cols-[minmax(0,1fr)_360px] xl:grid-cols-[minmax(0,1fr)_400px]"
    >
      <div>
        <div className="aspect-video w-full rounded-2xl bg-surface-card" />
        <div className="mt-4 h-7 w-3/4 rounded-lg bg-surface-card" />
        <div className="mt-4 flex items-center gap-3">
          <div className="h-11 w-11 rounded-full bg-surface-card" />
          <div className="h-10 w-32 rounded-full bg-surface-card" />
        </div>
        <div className="mt-4 h-28 w-full rounded-2xl bg-surface-card" />
      </div>
      <div className="space-y-3">
        {Array.from({ length: 5 }, (_, index) => (
          <div key={index} className="flex gap-3">
            <div className="aspect-video w-40 shrink-0 rounded-lg bg-surface-card" />
            <div className="flex-1 space-y-2 py-1">
              <div className="h-4 w-full rounded bg-surface-card" />
              <div className="h-3 w-2/3 rounded bg-surface-elevated" />
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}

async function WatchExperience({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  const video = getVideoById(id);

  if (!video) {
    notFound();
  }

  const recommendedVideos = getRecommendedVideos(video);
  const initialComments = getCommentsForVideo(video.id);

  return (
    <div className="mx-auto grid max-w-[1440px] grid-cols-1 gap-8 lg:grid-cols-[minmax(0,1fr)_360px] xl:grid-cols-[minmax(0,1fr)_400px]">
      <WatchHistoryRecorder videoId={video.id} />
      <div className="min-w-0">
        <VideoPlayer video={video} />
        <VideoDetails video={video} />
        <CommentsSection
          videoId={video.id}
          initialComments={initialComments}
        />
      </div>

      <div className="min-w-0">
        <RecommendedVideos videos={recommendedVideos} />
      </div>
    </div>
  );
}

export default function WatchPage({ params }: PageProps<"/watch/[id]">) {
  return (
    <Suspense fallback={<WatchPageSkeleton />}>
      <WatchExperience params={params} />
    </Suspense>
  );
}
