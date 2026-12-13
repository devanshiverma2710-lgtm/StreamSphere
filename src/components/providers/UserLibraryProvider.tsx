"use client";

import {
  createContext,
  useCallback,
  useContext,
  useMemo,
  useSyncExternalStore,
  type ReactNode,
} from "react";
import {
  buildPlaylistRecord,
  deriveAvatarInitials,
  getUserLibraryServerSnapshot,
  getUserLibrarySnapshot,
  subscribeUserLibrary,
  updateUserLibraryState,
} from "@/lib/userLibraryStore";
import type {
  Playlist,
  PlaylistVisibility,
  UserLibraryState,
  UserProfile,
} from "@/types/user";

export interface UserLibraryContextValue {
  state: UserLibraryState;
  isHydrated: boolean;
  updateProfile: (
    updates: Pick<UserProfile, "displayName" | "username" | "bio">,
  ) => void;
  isSubscribed: (channelId: string) => boolean;
  toggleSubscription: (channelId: string) => void;
  isLiked: (videoId: string) => boolean;
  isDisliked: (videoId: string) => boolean;
  toggleLike: (videoId: string) => void;
  toggleDislike: (videoId: string) => void;
  unlikeVideo: (videoId: string) => void;
  recordWatch: (videoId: string) => void;
  removeHistoryEntry: (videoId: string) => void;
  clearHistory: () => void;
  createPlaylist: (input: {
    title: string;
    description: string;
    visibility: PlaylistVisibility;
    initialVideoId?: string;
  }) => Playlist;
  updatePlaylist: (
    playlistId: string,
    updates: {
      title: string;
      description: string;
      visibility: PlaylistVisibility;
    },
  ) => void;
  deletePlaylist: (playlistId: string) => void;
  addVideoToPlaylist: (playlistId: string, videoId: string) => void;
  removeVideoFromPlaylist: (playlistId: string, videoId: string) => void;
  toggleVideoInPlaylist: (playlistId: string, videoId: string) => void;
}

const UserLibraryContext = createContext<UserLibraryContextValue | null>(null);

const noopSubscribe = () => () => {};

export function UserLibraryProvider({ children }: { children: ReactNode }) {
  const state = useSyncExternalStore(
    subscribeUserLibrary,
    getUserLibrarySnapshot,
    getUserLibraryServerSnapshot,
  );

  const isHydrated = useSyncExternalStore(
    noopSubscribe,
    () => true,
    () => false,
  );

  const updateProfile = useCallback(
    (updates: Pick<UserProfile, "displayName" | "username" | "bio">) => {
      const normalizedHandle = updates.username.trim().startsWith("@")
        ? updates.username.trim()
        : `@${updates.username.trim()}`;

      const cleanDisplayName = updates.displayName.trim() || "StreamSphere User";

      updateUserLibraryState((prev) => ({
        ...prev,
        profile: {
          ...prev.profile,
          displayName: cleanDisplayName,
          username: normalizedHandle === "@" ? "@streamsphere" : normalizedHandle,
          bio: updates.bio.trim(),
          avatarInitials: deriveAvatarInitials(cleanDisplayName),
        },
      }));
    },
    [],
  );

  const isSubscribed = useCallback(
    (channelId: string) => state.subscribedChannelIds.includes(channelId),
    [state.subscribedChannelIds],
  );

  const toggleSubscription = useCallback((channelId: string) => {
    updateUserLibraryState((prev) => {
      const exists = prev.subscribedChannelIds.includes(channelId);
      return {
        ...prev,
        subscribedChannelIds: exists
          ? prev.subscribedChannelIds.filter((id) => id !== channelId)
          : [channelId, ...prev.subscribedChannelIds],
      };
    });
  }, []);

  const isLiked = useCallback(
    (videoId: string) => state.likedVideoIds.includes(videoId),
    [state.likedVideoIds],
  );

  const isDisliked = useCallback(
    (videoId: string) => state.dislikedVideoIds.includes(videoId),
    [state.dislikedVideoIds],
  );

  const toggleLike = useCallback((videoId: string) => {
    updateUserLibraryState((prev) => {
      const alreadyLiked = prev.likedVideoIds.includes(videoId);
      return {
        ...prev,
        likedVideoIds: alreadyLiked
          ? prev.likedVideoIds.filter((id) => id !== videoId)
          : [videoId, ...prev.likedVideoIds],
        dislikedVideoIds: alreadyLiked
          ? prev.dislikedVideoIds
          : prev.dislikedVideoIds.filter((id) => id !== videoId),
      };
    });
  }, []);

  const toggleDislike = useCallback((videoId: string) => {
    updateUserLibraryState((prev) => {
      const alreadyDisliked = prev.dislikedVideoIds.includes(videoId);
      return {
        ...prev,
        dislikedVideoIds: alreadyDisliked
          ? prev.dislikedVideoIds.filter((id) => id !== videoId)
          : [videoId, ...prev.dislikedVideoIds],
        likedVideoIds: alreadyDisliked
          ? prev.likedVideoIds
          : prev.likedVideoIds.filter((id) => id !== videoId),
      };
    });
  }, []);

  const unlikeVideo = useCallback((videoId: string) => {
    updateUserLibraryState((prev) => {
      if (!prev.likedVideoIds.includes(videoId)) {
        return prev;
      }
      return {
        ...prev,
        likedVideoIds: prev.likedVideoIds.filter((id) => id !== videoId),
      };
    });
  }, []);

  const recordWatch = useCallback((videoId: string) => {
    const now = new Date().toISOString();
    updateUserLibraryState((prev) => ({
      ...prev,
      watchHistory: [
        { videoId, watchedAt: now },
        ...prev.watchHistory.filter((entry) => entry.videoId !== videoId),
      ],
    }));
  }, []);

  const removeHistoryEntry = useCallback((videoId: string) => {
    updateUserLibraryState((prev) => ({
      ...prev,
      watchHistory: prev.watchHistory.filter(
        (entry) => entry.videoId !== videoId,
      ),
    }));
  }, []);

  const clearHistory = useCallback(() => {
    updateUserLibraryState((prev) => ({
      ...prev,
      watchHistory: [],
    }));
  }, []);

  const createPlaylist = useCallback(
    (input: {
      title: string;
      description: string;
      visibility: PlaylistVisibility;
      initialVideoId?: string;
    }) => {
      const created = buildPlaylistRecord(input);
      updateUserLibraryState((prev) => ({
        ...prev,
        playlists: [created, ...prev.playlists],
      }));
      return created;
    },
    [],
  );

  const updatePlaylist = useCallback(
    (
      playlistId: string,
      updates: {
        title: string;
        description: string;
        visibility: PlaylistVisibility;
      },
    ) => {
      const now = new Date().toISOString();
      updateUserLibraryState((prev) => ({
        ...prev,
        playlists: prev.playlists.map((playlist) =>
          playlist.id === playlistId
            ? {
                ...playlist,
                title: updates.title.trim() || playlist.title,
                description: updates.description.trim(),
                visibility: updates.visibility,
                updatedAt: now,
              }
            : playlist,
        ),
      }));
    },
    [],
  );

  const deletePlaylist = useCallback((playlistId: string) => {
    updateUserLibraryState((prev) => ({
      ...prev,
      playlists: prev.playlists.filter((playlist) => playlist.id !== playlistId),
    }));
  }, []);

  const addVideoToPlaylist = useCallback(
    (playlistId: string, videoId: string) => {
      const now = new Date().toISOString();
      updateUserLibraryState((prev) => ({
        ...prev,
        playlists: prev.playlists.map((playlist) => {
          if (playlist.id !== playlistId || playlist.videoIds.includes(videoId)) {
            return playlist;
          }
          return {
            ...playlist,
            videoIds: [...playlist.videoIds, videoId],
            updatedAt: now,
          };
        }),
      }));
    },
    [],
  );

  const removeVideoFromPlaylist = useCallback(
    (playlistId: string, videoId: string) => {
      const now = new Date().toISOString();
      updateUserLibraryState((prev) => ({
        ...prev,
        playlists: prev.playlists.map((playlist) =>
          playlist.id === playlistId
            ? {
                ...playlist,
                videoIds: playlist.videoIds.filter((id) => id !== videoId),
                updatedAt: now,
              }
            : playlist,
        ),
      }));
    },
    [],
  );

  const toggleVideoInPlaylist = useCallback(
    (playlistId: string, videoId: string) => {
      const now = new Date().toISOString();
      updateUserLibraryState((prev) => ({
        ...prev,
        playlists: prev.playlists.map((playlist) => {
          if (playlist.id !== playlistId) {
            return playlist;
          }
          const exists = playlist.videoIds.includes(videoId);
          return {
            ...playlist,
            videoIds: exists
              ? playlist.videoIds.filter((id) => id !== videoId)
              : [...playlist.videoIds, videoId],
            updatedAt: now,
          };
        }),
      }));
    },
    [],
  );

  const value = useMemo<UserLibraryContextValue>(
    () => ({
      state,
      isHydrated,
      updateProfile,
      isSubscribed,
      toggleSubscription,
      isLiked,
      isDisliked,
      toggleLike,
      toggleDislike,
      unlikeVideo,
      recordWatch,
      removeHistoryEntry,
      clearHistory,
      createPlaylist,
      updatePlaylist,
      deletePlaylist,
      addVideoToPlaylist,
      removeVideoFromPlaylist,
      toggleVideoInPlaylist,
    }),
    [
      state,
      isHydrated,
      updateProfile,
      isSubscribed,
      toggleSubscription,
      isLiked,
      isDisliked,
      toggleLike,
      toggleDislike,
      unlikeVideo,
      recordWatch,
      removeHistoryEntry,
      clearHistory,
      createPlaylist,
      updatePlaylist,
      deletePlaylist,
      addVideoToPlaylist,
      removeVideoFromPlaylist,
      toggleVideoInPlaylist,
    ],
  );

  return (
    <UserLibraryContext.Provider value={value}>
      {children}
    </UserLibraryContext.Provider>
  );
}

export function useUserLibrary(): UserLibraryContextValue {
  const context = useContext(UserLibraryContext);
  if (!context) {
    throw new Error(
      "useUserLibrary must be used within a UserLibraryProvider.",
    );
  }
  return context;
}
