import type { NavItemId } from "@/types/navigation";

export const VIDEO_CATEGORIES = [
  "All",
  "Technology",
  "Coding",
  "Design",
  "Science",
  "Music",
  "Gaming",
  "Podcasts",
  "Film",
  "Live",
] as const;

export type VideoCategory = (typeof VIDEO_CATEGORIES)[number];

export type VideoTopicCategory = Exclude<VideoCategory, "All">;

export type VideoCollection = Exclude<NavItemId, "home">;

export interface Channel {
  id: string;
  name: string;
  handle: string;
  avatarInitials: string;
  avatarGradient: string;
  avatarUrl?: string;
  subscribersLabel: string;
  verified: boolean;
}

export interface Video {
  id: string;
  title: string;
  description: string;
  thumbnailUrl: string;
  thumbnailAlt: string;
  duration: string;
  viewsCount: number;
  viewsLabel: string;
  likesCount: number;
  publishedAt: string;
  uploadedLabel: string;
  category: VideoTopicCategory;
  tags: readonly string[];
  channel: Channel;
  isLive?: boolean;
  isShort?: boolean;
  collections?: readonly VideoCollection[];
}

export interface VideoComment {
  id: string;
  videoId: string;
  authorName: string;
  authorHandle: string;
  authorInitials: string;
  authorGradient: string;
  content: string;
  publishedLabel: string;
  likesCount: number;
  isPinned?: boolean;
}
