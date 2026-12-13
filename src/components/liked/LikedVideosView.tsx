"use client";

import Link from "next/link";
import { useMemo } from "react";
import { LikedVideosIcon } from "@/components/icons/Icons";
import { useUserLibrary } from "@/components/providers/UserLibraryProvider";
import { VideoGrid } from "@/components/video/VideoGrid";
import type { Video } from "@/types/video";

export interface LikedVideosViewProps {
  videos: readonly Video[];
}

export function LikedVideosView({ videos }: LikedVideosViewProps) {
  const { state, unlikeVideo } = useUserLibrary();

  const likedVideos = useMemo(() => {
    const videoById = new Map(videos.map((video) => [video.id, video]));
    return state.likedVideoIds
      .map((id) => videoById.get(id))
      .filter((video): video is Video => Boolean(video));
  }, [videos, state.likedVideoIds]);

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-border-subtle pb-5">
        <div>
          <p className="tabular-meta text-xs font-semibold tracking-wider text-accent-secondary uppercase">
            Library
          </p>
          <h1 className="mt-1 text-xl font-bold tracking-tight text-text-primary sm:text-2xl">
            Liked Videos
          </h1>
          <p className="mt-0.5 text-sm text-text-secondary">
            Synced directly with your reactions on video watch pages.
          </p>
        </div>

        <span className="tabular-meta rounded-full border border-border-subtle bg-surface-elevated px-3 py-1 text-xs text-text-secondary">
          {likedVideos.length} {likedVideos.length === 1 ? "video" : "videos"}
        </span>
      </div>

      {likedVideos.length === 0 ? (
        <section
          aria-label="No liked videos"
          className="flex flex-col items-center justify-center rounded-2xl border border-dashed border-border-strong bg-surface-elevated/40 px-6 py-16 text-center"
        >
          <div className="flex h-14 w-14 items-center justify-center rounded-2xl border border-border-subtle bg-surface-card text-text-secondary">
            <LikedVideosIcon size={24} />
          </div>
          <h2 className="mt-4 text-lg font-semibold text-text-primary">
            No liked videos yet
          </h2>
          <p className="mt-1.5 max-w-md text-sm text-text-secondary">
            Tap Like on any video watch page and it will appear right here.
          </p>
          <Link
            href="/"
            className="mt-6 inline-flex items-center rounded-full bg-accent-primary px-5 py-2 text-sm font-semibold text-white transition-colors hover:bg-accent-primary-hover active:scale-95"
          >
            Discover videos
          </Link>
        </section>
      ) : (
        <VideoGrid
          videos={likedVideos}
          renderItemFooter={(video) => (
            <div className="flex items-center justify-between gap-2 text-xs">
              <span className="tabular-meta text-accent-secondary">Liked</span>

              <button
                type="button"
                onClick={() => unlikeVideo(video.id)}
                aria-label={`Unlike ${video.title}`}
                className="inline-flex items-center gap-1.5 rounded-full border border-border-subtle bg-surface-card px-3 py-1 text-xs font-medium text-text-secondary transition-colors hover:border-border-strong hover:bg-surface-hover hover:text-text-primary"
              >
                <LikedVideosIcon
                  size={13}
                  filled
                  className="text-accent-secondary"
                />
                <span>Unlike</span>
              </button>
            </div>
          )}
        />
      )}
    </div>
  );
}
