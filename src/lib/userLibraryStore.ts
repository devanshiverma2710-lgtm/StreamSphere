import { INITIAL_USER_LIBRARY_STATE } from "@/data/mockUserLibrary";
import type {
  Playlist,
  PlaylistVisibility,
  UserLibraryState,
  UserProfile,
  WatchHistoryEntry,
} from "@/types/user";

const STORAGE_KEY = "streamsphere:user-library:v1";

type Listener = () => void;

const listeners = new Set<Listener>();
let cachedState: UserLibraryState | null = null;
let isStorageListenerAttached = false;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function normalizeStringArray(
  value: unknown,
  fallback: readonly string[],
): readonly string[] {
  if (!Array.isArray(value)) {
    return fallback;
  }
  return value.filter((item): item is string => typeof item === "string");
}

function normalizeProfile(value: unknown): UserProfile {
  if (!isRecord(value)) {
    return INITIAL_USER_LIBRARY_STATE.profile;
  }

  const defaults = INITIAL_USER_LIBRARY_STATE.profile;
  return {
    displayName:
      typeof value.displayName === "string" && value.displayName.trim()
        ? value.displayName
        : defaults.displayName,
    username:
      typeof value.username === "string" && value.username.trim()
        ? value.username
        : defaults.username,
    bio: typeof value.bio === "string" ? value.bio : defaults.bio,
    avatarInitials:
      typeof value.avatarInitials === "string" && value.avatarInitials.trim()
        ? value.avatarInitials
        : defaults.avatarInitials,
    avatarGradient:
      typeof value.avatarGradient === "string" && value.avatarGradient.trim()
        ? value.avatarGradient
        : defaults.avatarGradient,
  };
}

function normalizeHistory(value: unknown): readonly WatchHistoryEntry[] {
  if (!Array.isArray(value)) {
    return INITIAL_USER_LIBRARY_STATE.watchHistory;
  }

  return value.filter(
    (item): item is WatchHistoryEntry =>
      isRecord(item) &&
      typeof item.videoId === "string" &&
      typeof item.watchedAt === "string",
  );
}

function normalizePlaylists(value: unknown): readonly Playlist[] {
  if (!Array.isArray(value)) {
    return INITIAL_USER_LIBRARY_STATE.playlists;
  }

  return value
    .filter(
      (item): item is Record<string, unknown> =>
        isRecord(item) &&
        typeof item.id === "string" &&
        typeof item.title === "string",
    )
    .map((item) => ({
      id: item.id as string,
      title: item.title as string,
      description: typeof item.description === "string" ? item.description : "",
      visibility:
        item.visibility === "private" || item.visibility === "public"
          ? item.visibility
          : "public",
      videoIds: normalizeStringArray(item.videoIds, []),
      createdAt:
        typeof item.createdAt === "string"
          ? item.createdAt
          : new Date(0).toISOString(),
      updatedAt:
        typeof item.updatedAt === "string"
          ? item.updatedAt
          : new Date(0).toISOString(),
    }));
}

function readStateFromStorage(): UserLibraryState {
  if (typeof window === "undefined") {
    return INITIAL_USER_LIBRARY_STATE;
  }

  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) {
      return INITIAL_USER_LIBRARY_STATE;
    }

    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed)) {
      return INITIAL_USER_LIBRARY_STATE;
    }

    return {
      profile: normalizeProfile(parsed.profile),
      subscribedChannelIds: normalizeStringArray(
        parsed.subscribedChannelIds,
        INITIAL_USER_LIBRARY_STATE.subscribedChannelIds,
      ),
      likedVideoIds: normalizeStringArray(
        parsed.likedVideoIds,
        INITIAL_USER_LIBRARY_STATE.likedVideoIds,
      ),
      dislikedVideoIds: normalizeStringArray(
        parsed.dislikedVideoIds,
        INITIAL_USER_LIBRARY_STATE.dislikedVideoIds,
      ),
      watchHistory: normalizeHistory(parsed.watchHistory),
      playlists: normalizePlaylists(parsed.playlists),
    };
  } catch {
    return INITIAL_USER_LIBRARY_STATE;
  }
}

function persistState(nextState: UserLibraryState) {
  if (typeof window === "undefined") {
    return;
  }
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(nextState));
  } catch {
    // Ignore storage quota or private-mode errors gracefully.
  }
}

function emitChange() {
  for (const listener of listeners) {
    listener();
  }
}

export function subscribeUserLibrary(listener: Listener): () => void {
  listeners.add(listener);

  if (typeof window !== "undefined" && !isStorageListenerAttached) {
    isStorageListenerAttached = true;
    window.addEventListener("storage", (event) => {
      if (event.key === STORAGE_KEY) {
        cachedState = readStateFromStorage();
        emitChange();
      }
    });
  }

  return () => {
    listeners.delete(listener);
  };
}

export function getUserLibrarySnapshot(): UserLibraryState {
  if (typeof window === "undefined") {
    return INITIAL_USER_LIBRARY_STATE;
  }
  if (!cachedState) {
    cachedState = readStateFromStorage();
  }
  return cachedState;
}

export function getUserLibraryServerSnapshot(): UserLibraryState {
  return INITIAL_USER_LIBRARY_STATE;
}

export function updateUserLibraryState(
  updater: (prev: UserLibraryState) => UserLibraryState,
) {
  const current = getUserLibrarySnapshot();
  const next = updater(current);
  if (next === current) {
    return;
  }
  cachedState = next;
  persistState(next);
  emitChange();
}

export function deriveAvatarInitials(displayName: string): string {
  const parts = displayName.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) {
    return "SS";
  }
  const first = parts[0] ?? "";
  if (parts.length === 1) {
    return first.slice(0, 2).toUpperCase();
  }
  const last = parts[parts.length - 1] ?? "";
  return `${first.charAt(0)}${last.charAt(0)}`.toUpperCase();
}

export function buildPlaylistRecord(input: {
  title: string;
  description: string;
  visibility: PlaylistVisibility;
  initialVideoId?: string;
}): Playlist {
  const now = new Date().toISOString();
  const slug = input.title
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/(^-|-$)/g, "")
    .slice(0, 28);

  return {
    id: `pl-${slug || "collection"}-${Date.now().toString(36)}`,
    title: input.title.trim(),
    description: input.description.trim(),
    visibility: input.visibility,
    videoIds: input.initialVideoId ? [input.initialVideoId] : [],
    createdAt: now,
    updatedAt: now,
  };
}
