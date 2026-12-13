export type PlaylistVisibility = "public" | "private";

export interface UserProfile {
  displayName: string;
  username: string;
  bio: string;
  avatarInitials: string;
  avatarGradient: string;
}

export interface Playlist {
  id: string;
  title: string;
  description: string;
  visibility: PlaylistVisibility;
  videoIds: readonly string[];
  createdAt: string;
  updatedAt: string;
}

export interface WatchHistoryEntry {
  videoId: string;
  watchedAt: string;
}

export interface UserLibraryState {
  profile: UserProfile;
  subscribedChannelIds: readonly string[];
  likedVideoIds: readonly string[];
  dislikedVideoIds: readonly string[];
  watchHistory: readonly WatchHistoryEntry[];
  playlists: readonly Playlist[];
}
