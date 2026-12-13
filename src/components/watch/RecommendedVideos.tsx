import { VideoCard } from "@/components/video/VideoCard";
import type { Video } from "@/types/video";

export interface RecommendedVideosProps {
  videos: readonly Video[];
}

export function RecommendedVideos({ videos }: RecommendedVideosProps) {
  return (
    <aside aria-label="Recommended videos" className="flex flex-col gap-4">
      <div className="flex items-center justify-between">
        <h2 className="text-base font-bold tracking-tight text-text-primary">
          Up Next
        </h2>
        <span className="tabular-meta text-xs text-text-muted">
          {videos.length} videos
        </span>
      </div>

      <div className="flex flex-col gap-3.5">
        {videos.map((video) => (
          <VideoCard key={video.id} video={video} variant="compact" />
        ))}
      </div>
    </aside>
  );
}
