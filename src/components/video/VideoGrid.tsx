import type { ReactNode } from "react";
import { SearchIcon } from "@/components/icons/Icons";
import { VideoCard, VideoCardSkeleton } from "@/components/video/VideoCard";
import type { Video } from "@/types/video";

export interface VideoGridProps {
  videos: readonly Video[];
  isLoading?: boolean;
  skeletonCount?: number;
  emptyTitle?: string;
  emptyDescription?: string;
  onResetFilters?: () => void;
  onSelectVideo?: (video: Video) => void;
  renderItemFooter?: (video: Video) => ReactNode;
}

export function VideoGrid({
  videos,
  isLoading = false,
  skeletonCount = 8,
  emptyTitle = "No videos found",
  emptyDescription = "Try adjusting your search keywords or switching categories.",
  onResetFilters,
  onSelectVideo,
  renderItemFooter,
}: VideoGridProps) {
  if (isLoading) {
    return (
      <div
        aria-busy="true"
        aria-label="Loading videos"
        className="grid grid-cols-1 gap-x-5 gap-y-8 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4"
      >
        {Array.from({ length: skeletonCount }, (_, index) => (
          <VideoCardSkeleton key={index} />
        ))}
      </div>
    );
  }

  if (videos.length === 0) {
    return (
      <section
        aria-label="Empty results"
        className="flex flex-col items-center justify-center rounded-2xl border border-dashed border-border-strong bg-surface-elevated/40 px-6 py-16 text-center"
      >
        <div className="flex h-14 w-14 items-center justify-center rounded-2xl border border-border-subtle bg-surface-card text-text-secondary">
          <SearchIcon size={24} />
        </div>
        <h2 className="mt-4 text-lg font-semibold text-text-primary">
          {emptyTitle}
        </h2>
        <p className="mt-1.5 max-w-md text-sm text-text-secondary">
          {emptyDescription}
        </p>
        {onResetFilters ? (
          <button
            type="button"
            onClick={onResetFilters}
            className="mt-5 inline-flex items-center rounded-full bg-accent-primary px-5 py-2 text-sm font-semibold text-white transition-colors hover:bg-accent-primary-hover active:scale-95"
          >
            Reset filters
          </button>
        ) : null}
      </section>
    );
  }

  return (
    <div className="grid grid-cols-1 gap-x-5 gap-y-8 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
      {videos.map((video, index) => {
        const footer = renderItemFooter?.(video);

        if (!footer) {
          return (
            <VideoCard
              key={video.id}
              video={video}
              priority={index < 4}
              onSelect={onSelectVideo}
            />
          );
        }

        return (
          <div
            key={video.id}
            className="flex flex-col gap-2.5 rounded-2xl border border-border-subtle bg-surface-elevated/35 p-3 transition-colors hover:border-border-strong"
          >
            <VideoCard
              video={video}
              priority={index < 4}
              onSelect={onSelectVideo}
            />
            <div className="border-t border-border-subtle/80 pt-2.5">
              {footer}
            </div>
          </div>
        );
      })}
    </div>
  );
}
