"use client";

import { useMemo, useState } from "react";
import { CategoryFilterBar } from "@/components/feed/CategoryFilterBar";
import { useStreamSphereLayout } from "@/components/layout/StreamSphereShell";
import { VideoGrid } from "@/components/video/VideoGrid";
import { filterAndRankVideos } from "@/lib/search";
import type { NavItemId } from "@/types/navigation";
import type { Video, VideoCategory } from "@/types/video";

export interface HomeFeedProps {
  videos: readonly Video[];
  categories: readonly VideoCategory[];
}

const SECTION_HEADINGS: Partial<
  Record<NavItemId, { title: string; subtitle: string }>
> = {
  home: {
    title: "Recommended",
    subtitle: "Fresh picks across tech, design, science, music, and gaming",
  },
  shorts: {
    title: "Shorts",
    subtitle: "Bite-sized breakdowns and quick visual clips",
  },
};

const DEFAULT_SECTION_HEADING = {
  title: "Recommended",
  subtitle: "Fresh picks across tech, design, science, music, and gaming",
};

export function HomeFeed({ videos, categories }: HomeFeedProps) {
  const { searchQuery, activeNav, resetFeedFilters } = useStreamSphereLayout();
  const [selectedCategory, setSelectedCategory] = useState<VideoCategory>("All");

  const filteredVideos = useMemo(() => {
    const bySectionAndCategory = videos.filter((video) => {
      if (activeNav !== "home") {
        const inCollection = video.collections?.includes(activeNav) ?? false;
        const matchesShort = activeNav === "shorts" && Boolean(video.isShort);
        if (!inCollection && !matchesShort) {
          return false;
        }
      }

      if (selectedCategory !== "All" && video.category !== selectedCategory) {
        return false;
      }

      return true;
    });

    if (!searchQuery.trim()) {
      return bySectionAndCategory;
    }

    return filterAndRankVideos(searchQuery, bySectionAndCategory);
  }, [videos, activeNav, selectedCategory, searchQuery]);

  const sectionMeta = SECTION_HEADINGS[activeNav] ?? DEFAULT_SECTION_HEADING;
  const hasActiveFilters =
    activeNav !== "home" ||
    selectedCategory !== "All" ||
    searchQuery.trim().length > 0;

  function handleResetAll() {
    setSelectedCategory("All");
    resetFeedFilters();
  }

  return (
    <div className="flex flex-col gap-6">
      <CategoryFilterBar
        categories={categories}
        selectedCategory={selectedCategory}
        onSelectCategory={setSelectedCategory}
      />

      {/* Contextual Feed Header */}
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold tracking-tight text-text-primary sm:text-2xl">
            {sectionMeta.title}
          </h1>
          <p className="mt-0.5 text-sm text-text-secondary">
            {searchQuery.trim()
              ? `Results matching "${searchQuery.trim()}"`
              : sectionMeta.subtitle}
          </p>
        </div>

        <div className="flex items-center gap-3">
          <span className="tabular-meta rounded-full border border-border-subtle bg-surface-elevated px-3 py-1 text-xs text-text-secondary">
            {filteredVideos.length}{" "}
            {filteredVideos.length === 1 ? "video" : "videos"}
          </span>

          {hasActiveFilters ? (
            <button
              type="button"
              onClick={handleResetAll}
              className="text-xs font-medium text-accent-secondary transition-colors hover:text-text-primary"
            >
              Clear filters
            </button>
          ) : null}
        </div>
      </div>

      <VideoGrid
        videos={filteredVideos}
        onResetFilters={hasActiveFilters ? handleResetAll : undefined}
        emptyTitle="No matching videos"
        emptyDescription={
          searchQuery.trim()
            ? `Nothing matched "${searchQuery.trim()}" in ${selectedCategory === "All" ? sectionMeta.title : selectedCategory}.`
            : "No videos are currently available in this filter."
        }
      />
    </div>
  );
}
