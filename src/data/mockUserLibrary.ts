import type { UserLibraryState, UserProfile } from "@/types/user";

export const DEFAULT_USER_PROFILE: UserProfile = {
  displayName: "Devanshi Verma",
  username: "@devanshi",
  bio: "Frontend architect exploring dark UI systems, TypeScript performance, and distributed streaming platforms.",
  avatarInitials: "DV",
  avatarGradient: "from-indigo-500 to-cyan-400",
};

export const INITIAL_USER_LIBRARY_STATE: UserLibraryState = {
  profile: DEFAULT_USER_PROFILE,
  subscribedChannelIds: [
    "ch-bytecraft",
    "ch-lumina",
    "ch-nocturne",
    "ch-silicon",
    "ch-pixelpulse",
  ],
  likedVideoIds: [
    "vid-edge-apis",
    "vid-ui-motion",
    "vid-jwst-infrared",
    "vid-silicon-chips",
    "vid-nordic-cinema",
  ],
  dislikedVideoIds: [],
  watchHistory: [
    { videoId: "vid-edge-apis", watchedAt: "2026-12-10T18:30:00.000Z" },
    { videoId: "vid-jwst-infrared", watchedAt: "2026-12-10T15:10:00.000Z" },
    { videoId: "vid-cyber-drift", watchedAt: "2026-12-09T21:45:00.000Z" },
    { videoId: "vid-silicon-chips", watchedAt: "2026-12-08T19:20:00.000Z" },
  ],
  playlists: [
    {
      id: "pl-frontend-systems",
      title: "Frontend & Edge Architecture",
      description:
        "Deep dives into Next.js, TypeScript, React compiler internals, and high-craft dark UI systems.",
      visibility: "public",
      videoIds: ["vid-edge-apis", "vid-ui-motion", "vid-react-compiler"],
      createdAt: "2026-12-01T10:00:00.000Z",
      updatedAt: "2026-12-08T14:00:00.000Z",
    },
    {
      id: "pl-weekend-watch",
      title: "Weekend Cinema & Sound",
      description:
        "Color grading breakdowns, modular synth sessions, and ambient focus streams.",
      visibility: "private",
      videoIds: ["vid-nordic-cinema", "vid-analog-synth", "vid-lofi-live"],
      createdAt: "2026-12-03T16:20:00.000Z",
      updatedAt: "2026-12-07T09:15:00.000Z",
    },
  ],
};
