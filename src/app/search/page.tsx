import type { Metadata } from "next";
import { Suspense } from "react";
import {
  SearchResultsSkeleton,
  SearchResultsView,
} from "@/components/search/SearchResultsView";
import { searchVideos } from "@/data/mockVideos";

export const metadata: Metadata = {
  title: "Search",
  description:
    "Search videos across StreamSphere by title, channel, topic, or description.",
};

function normalizeSearchParam(
  value: string | string[] | undefined,
): string {
  if (Array.isArray(value)) {
    return value[0] ?? "";
  }
  return value ?? "";
}

async function SearchResultsLoader({
  searchParams,
}: {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const resolvedParams = await searchParams;
  const query = normalizeSearchParam(resolvedParams.q);
  const results = searchVideos(query);

  return <SearchResultsView query={query} results={results} />;
}

export default function SearchPage({ searchParams }: PageProps<"/search">) {
  return (
    <Suspense fallback={<SearchResultsSkeleton />}>
      <SearchResultsLoader searchParams={searchParams} />
    </Suspense>
  );
}
