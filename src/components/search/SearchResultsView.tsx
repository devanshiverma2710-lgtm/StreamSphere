import Link from "next/link";
import { CloseIcon, SearchIcon } from "@/components/icons/Icons";
import { VideoCardSkeleton } from "@/components/video/VideoCard";
import { VideoGrid } from "@/components/video/VideoGrid";
import type { Video } from "@/types/video";

export interface SearchResultsViewProps {
  query: string;
  results: readonly Video[];
  suggestedQueries?: readonly string[];
}

const DEFAULT_SUGGESTED_QUERIES = [
  "react",
  "design",
  "ByteCraft",
  "space",
  "synth",
  "shorts",
] as const;

export function SearchResultsSkeleton() {
  return (
    <div
      aria-busy="true"
      aria-label="Loading search results"
      className="flex flex-col gap-6"
    >
      <div className="flex flex-col gap-2 border-b border-border-subtle pb-5 animate-pulse">
        <div className="h-7 w-64 rounded-lg bg-surface-card" />
        <div className="h-4 w-40 rounded bg-surface-elevated" />
      </div>
      <div className="grid grid-cols-1 gap-x-5 gap-y-8 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
        {Array.from({ length: 4 }, (_, index) => (
          <VideoCardSkeleton key={index} />
        ))}
      </div>
    </div>
  );
}

export function SearchResultsView({
  query,
  results,
  suggestedQueries = DEFAULT_SUGGESTED_QUERIES,
}: SearchResultsViewProps) {
  const trimmedQuery = query.trim();

  if (!trimmedQuery) {
    return (
      <section
        aria-label="Search StreamSphere"
        className="mx-auto flex max-w-2xl flex-col items-center justify-center rounded-2xl border border-border-subtle bg-surface-elevated/50 px-6 py-14 text-center"
      >
        <div className="flex h-14 w-14 items-center justify-center rounded-2xl border border-border-strong bg-surface-card text-accent-secondary">
          <SearchIcon size={24} />
        </div>
        <h1 className="mt-4 text-xl font-bold tracking-tight text-text-primary sm:text-2xl">
          Search StreamSphere
        </h1>
        <p className="mt-1.5 max-w-md text-sm text-text-secondary">
          Enter a keyword in the top search bar to explore videos by title,
          channel, topic, or description.
        </p>

        <div className="mt-6 flex flex-wrap items-center justify-center gap-2">
          {suggestedQueries.map((term) => (
            <Link
              key={term}
              href={`/search?q=${encodeURIComponent(term)}`}
              className="rounded-full border border-border-subtle bg-surface-card px-3.5 py-1.5 text-xs font-medium text-text-secondary transition-colors hover:border-border-strong hover:bg-surface-hover hover:text-text-primary"
            >
              {term}
            </Link>
          ))}
        </div>

        <Link
          href="/"
          className="mt-7 text-xs font-semibold text-accent-secondary transition-colors hover:text-text-primary"
        >
          Return to Homepage
        </Link>
      </section>
    );
  }

  return (
    <div className="flex flex-col gap-6">
      {/* Search Header */}
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-border-subtle pb-5">
        <div>
          <p className="tabular-meta text-xs font-semibold tracking-wider text-accent-secondary uppercase">
            Search Results
          </p>
          <h1 className="mt-1 text-xl font-bold tracking-tight text-text-primary sm:text-2xl">
            Results for &ldquo;{trimmedQuery}&rdquo;
          </h1>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <span className="tabular-meta rounded-full border border-border-subtle bg-surface-elevated px-3 py-1 text-xs text-text-secondary">
            {results.length} {results.length === 1 ? "result" : "results"}
          </span>

          <Link
            href="/search"
            aria-label="Clear search query"
            className="inline-flex items-center gap-1.5 rounded-full border border-border-subtle bg-surface-card px-3.5 py-1.5 text-xs font-medium text-text-secondary transition-colors hover:border-border-strong hover:bg-surface-hover hover:text-text-primary"
          >
            <CloseIcon size={13} />
            <span>Clear search</span>
          </Link>
        </div>
      </div>

      {/* Results Grid or Graceful Zero-Result State */}
      {results.length === 0 ? (
        <section
          aria-label="No search results"
          className="flex flex-col items-center justify-center rounded-2xl border border-dashed border-border-strong bg-surface-elevated/40 px-6 py-16 text-center"
        >
          <div className="flex h-14 w-14 items-center justify-center rounded-2xl border border-border-subtle bg-surface-card text-text-secondary">
            <SearchIcon size={24} />
          </div>
          <h2 className="mt-4 text-lg font-semibold text-text-primary">
            No videos found for &ldquo;{trimmedQuery}&rdquo;
          </h2>
          <p className="mt-1.5 max-w-md text-sm text-text-secondary">
            Try different keywords, check spelling, or pick one of the popular
            topics below.
          </p>

          <div className="mt-5 flex flex-wrap items-center justify-center gap-2">
            {suggestedQueries.slice(0, 4).map((term) => (
              <Link
                key={term}
                href={`/search?q=${encodeURIComponent(term)}`}
                className="rounded-full border border-border-subtle bg-surface-card px-3 py-1 text-xs font-medium text-text-secondary transition-colors hover:border-border-strong hover:bg-surface-hover hover:text-text-primary"
              >
                {term}
              </Link>
            ))}
          </div>

          <div className="mt-6 flex flex-wrap items-center justify-center gap-3">
            <Link
              href="/search"
              className="inline-flex items-center rounded-full bg-accent-primary px-5 py-2 text-sm font-semibold text-white transition-colors hover:bg-accent-primary-hover active:scale-95"
            >
              Clear search
            </Link>
            <Link
              href="/"
              className="inline-flex items-center rounded-full border border-border-subtle bg-surface-card px-5 py-2 text-sm font-semibold text-text-primary transition-colors hover:border-border-strong hover:bg-surface-hover"
            >
              Browse Home
            </Link>
          </div>
        </section>
      ) : (
        <VideoGrid videos={results} />
      )}
    </div>
  );
}
