"use client";

import Link from "next/link";
import { useMemo } from "react";
import { CloseIcon, HistoryIcon, TrashIcon } from "@/components/icons/Icons";
import { useUserLibrary } from "@/components/providers/UserLibraryProvider";
import { VideoGrid } from "@/components/video/VideoGrid";
import type { Video } from "@/types/video";

export interface HistoryViewProps {
  videos: readonly Video[];
}

function formatWatchedTimestamp(isoTimestamp: string): string {
  const date = new Date(isoTimestamp);
  if (Number.isNaN(date.getTime())) {
    return "Recently watched";
  }

  return new Intl.DateTimeFormat("en-US", {
    month: "short",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit",
  }).format(date);
}

export function HistoryView({ videos }: HistoryViewProps) {
  const { state, removeHistoryEntry, clearHistory } = useUserLibrary();

  const { historyVideos, watchedAtByVideoId } = useMemo(() => {
    const videoById = new Map(videos.map((video) => [video.id, video]));
    const resolvedVideos: Video[] = [];
    const timestamps = new Map<string, string>();

    for (const entry of state.watchHistory) {
      const video = videoById.get(entry.videoId);
      if (video) {
        resolvedVideos.push(video);
        timestamps.set(video.id, entry.watchedAt);
      }
    }

    return { historyVideos: resolvedVideos, watchedAtByVideoId: timestamps };
  }, [videos, state.watchHistory]);

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-border-subtle pb-5">
        <div>
          <p className="tabular-meta text-xs font-semibold tracking-wider text-accent-secondary uppercase">
            Library
          </p>
          <h1 className="mt-1 text-xl font-bold tracking-tight text-text-primary sm:text-2xl">
            Watch History
          </h1>
          <p className="mt-0.5 text-sm text-text-secondary">
            Videos you opened recently, stored locally in your browser.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <span className="tabular-meta rounded-full border border-border-subtle bg-surface-elevated px-3 py-1 text-xs text-text-secondary">
            {historyVideos.length}{" "}
            {historyVideos.length === 1 ? "video" : "videos"}
          </span>

          {historyVideos.length > 0 ? (
            <button
              type="button"
              onClick={clearHistory}
              className="inline-flex items-center gap-1.5 rounded-full border border-border-subtle bg-surface-card px-3.5 py-1.5 text-xs font-semibold text-text-secondary transition-colors hover:border-rose-500/40 hover:bg-rose-500/10 hover:text-rose-300 active:scale-95"
            >
              <TrashIcon size={14} />
              <span>Clear all history</span>
            </button>
          ) : null}
        </div>
      </div>

      {historyVideos.length === 0 ? (
        <section
          aria-label="Empty watch history"
          className="flex flex-col items-center justify-center rounded-2xl border border-dashed border-border-strong bg-surface-elevated/40 px-6 py-16 text-center"
        >
          <div className="flex h-14 w-14 items-center justify-center rounded-2xl border border-border-subtle bg-surface-card text-text-secondary">
            <HistoryIcon size={24} />
          </div>
          <h2 className="mt-4 text-lg font-semibold text-text-primary">
            Your watch history is empty
          </h2>
          <p className="mt-1.5 max-w-md text-sm text-text-secondary">
            Any video you open will automatically appear here so you can easily
            revisit it later.
          </p>
          <Link
            href="/"
            className="mt-6 inline-flex items-center rounded-full bg-accent-primary px-5 py-2 text-sm font-semibold text-white transition-colors hover:bg-accent-primary-hover active:scale-95"
          >
            Explore videos
          </Link>
        </section>
      ) : (
        <VideoGrid
          videos={historyVideos}
          renderItemFooter={(video) => {
            const watchedAt = watchedAtByVideoId.get(video.id) ?? "";
            return (
              <div className="flex items-center justify-between gap-2 text-xs">
                <span className="tabular-meta truncate text-text-muted">
                  Watched {formatWatchedTimestamp(watchedAt)}
                </span>

                <button
                  type="button"
                  onClick={() => removeHistoryEntry(video.id)}
                  aria-label={`Remove ${video.title} from watch history`}
                  className="inline-flex shrink-0 items-center gap-1 rounded-full px-2.5 py-1 text-xs font-medium text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
                >
                  <CloseIcon size={13} />
                  <span>Remove</span>
                </button>
              </div>
            );
          }}
        />
      )}
    </div>
  );
}
