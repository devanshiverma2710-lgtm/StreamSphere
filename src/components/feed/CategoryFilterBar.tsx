"use client";

import { useRef } from "react";
import { ChevronIcon } from "@/components/icons/Icons";
import type { VideoCategory } from "@/types/video";

export interface CategoryFilterBarProps {
  categories: readonly VideoCategory[];
  selectedCategory: VideoCategory;
  onSelectCategory: (category: VideoCategory) => void;
}

export function CategoryFilterBar({
  categories,
  selectedCategory,
  onSelectCategory,
}: CategoryFilterBarProps) {
  const scrollContainerRef = useRef<HTMLDivElement>(null);

  function scrollByOffset(direction: "left" | "right") {
    const container = scrollContainerRef.current;
    if (!container) {
      return;
    }

    const offset = direction === "left" ? -240 : 240;
    container.scrollBy({ left: offset, behavior: "smooth" });
  }

  return (
    <section
      aria-label="Category filters"
      className="sticky top-navbar z-30 -mx-4 border-b border-border-subtle bg-surface-base/90 px-4 py-3 backdrop-blur-md sm:-mx-6 sm:px-6 lg:-mx-8 lg:px-8"
    >
      <div className="relative flex items-center gap-2">
        <button
          type="button"
          onClick={() => scrollByOffset("left")}
          aria-label="Scroll categories left"
          className="hidden h-8 w-8 shrink-0 items-center justify-center rounded-full border border-border-subtle bg-surface-elevated text-text-secondary transition-colors hover:border-border-strong hover:bg-surface-hover hover:text-text-primary md:inline-flex"
        >
          <ChevronIcon direction="left" size={16} />
        </button>

        <div
          ref={scrollContainerRef}
          className="no-scrollbar flex flex-1 items-center gap-2 overflow-x-auto scroll-smooth py-0.5"
        >
          {categories.map((category) => {
            const isActive = category === selectedCategory;

            return (
              <button
                key={category}
                type="button"
                aria-pressed={isActive}
                onClick={() => onSelectCategory(category)}
                className={`shrink-0 rounded-full px-3.5 py-1.5 text-sm transition-all active:scale-95 ${
                  isActive
                    ? "bg-text-primary font-semibold text-surface-base shadow-sm shadow-white/10"
                    : "border border-border-subtle bg-surface-card text-text-secondary font-medium hover:border-border-strong hover:bg-surface-hover hover:text-text-primary"
                }`}
              >
                {category}
              </button>
            );
          })}
        </div>

        <button
          type="button"
          onClick={() => scrollByOffset("right")}
          aria-label="Scroll categories right"
          className="hidden h-8 w-8 shrink-0 items-center justify-center rounded-full border border-border-subtle bg-surface-elevated text-text-secondary transition-colors hover:border-border-strong hover:bg-surface-hover hover:text-text-primary md:inline-flex"
        >
          <ChevronIcon direction="right" size={16} />
        </button>
      </div>
    </section>
  );
}
