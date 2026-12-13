import type { Video } from "@/types/video";

function getSearchRelevanceScore(video: Video, normalizedQuery: string): number {
  let score = 0;

  if (video.title.toLowerCase().includes(normalizedQuery)) {
    score += 4;
  }
  if (
    video.channel.name.toLowerCase().includes(normalizedQuery) ||
    video.channel.handle.toLowerCase().includes(normalizedQuery)
  ) {
    score += 3;
  }
  if (video.category.toLowerCase().includes(normalizedQuery)) {
    score += 2;
  }
  if (video.tags.some((tag) => tag.toLowerCase().includes(normalizedQuery))) {
    score += 2;
  }
  if (video.description.toLowerCase().includes(normalizedQuery)) {
    score += 1;
  }

  return score;
}

export function filterAndRankVideos(
  query: string,
  videos: readonly Video[],
): readonly Video[] {
  const normalizedQuery = query.trim().toLowerCase();
  if (!normalizedQuery) {
    return [];
  }

  return videos
    .map((video) => ({
      video,
      score: getSearchRelevanceScore(video, normalizedQuery),
    }))
    .filter((entry) => entry.score > 0)
    .sort((a, b) => {
      if (b.score !== a.score) {
        return b.score - a.score;
      }
      return b.video.viewsCount - a.video.viewsCount;
    })
    .map((entry) => entry.video);
}

export function getRankedSuggestions(
  query: string,
  videos: readonly Video[],
  limit = 6,
): readonly Video[] {
  return filterAndRankVideos(query, videos).slice(0, limit);
}
