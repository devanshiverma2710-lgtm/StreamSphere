import { filterAndRankVideos, getRankedSuggestions } from "@/lib/search";
import type { Channel, Video, VideoComment } from "@/types/video";

export const MOCK_VIDEOS: readonly Video[] = [
  {
    id: "vid-edge-apis",
    title: "Designing Sub-50ms Edge APIs in TypeScript & Next.js",
    description:
      "A deep architectural walkthrough of cutting cold-start latency and designing predictable edge request pipelines in TypeScript.\n\nWe cover regional data locality, stale-while-revalidate caching headers, streaming JSON payloads, and strict runtime validation without bloating your bundle.",
    thumbnailUrl: "/thumbnails/edge-apis.svg",
    thumbnailAlt: "Code editor and distributed edge network node topology",
    duration: "24:18",
    viewsCount: 412000,
    viewsLabel: "412K views",
    likesCount: 18400,
    publishedAt: "2026-12-08T14:00:00Z",
    uploadedLabel: "2 days ago",
    category: "Coding",
    tags: ["typescript", "nextjs", "edge", "architecture", "performance"],
    channel: {
      id: "ch-bytecraft",
      name: "ByteCraft",
      handle: "@bytecraft",
      avatarInitials: "BC",
      avatarGradient: "from-indigo-500 to-cyan-400",
      subscribersLabel: "485K subscribers",
      verified: true,
    },
    collections: ["subscriptions", "history", "playlists", "liked"],
  },
  {
    id: "vid-ui-motion",
    title: "Dark UI Motion Systems: Micro-Interactions That Feel Effortless",
    description:
      "Great motion design stays out of the user's way while reinforcing spatial hierarchy.\n\nIn this breakdown, we inspect timing curves, reduced-motion accessibility fallbacks, surface elevation contrast in dark interfaces, and crisp hover transitions built purely with Tailwind CSS.",
    thumbnailUrl: "/thumbnails/ui-motion.svg",
    thumbnailAlt: "Glassmorphic interface cards connected by cubic-bezier motion curves",
    duration: "16:45",
    viewsCount: 198400,
    viewsLabel: "198K views",
    likesCount: 11200,
    publishedAt: "2026-12-06T18:30:00Z",
    uploadedLabel: "4 days ago",
    category: "Design",
    tags: ["ui", "ux", "motion", "dark theme", "design systems"],
    channel: {
      id: "ch-lumina",
      name: "Lumina Studio",
      handle: "@luminastudio",
      avatarInitials: "LS",
      avatarGradient: "from-fuchsia-500 to-indigo-500",
      subscribersLabel: "310K subscribers",
      verified: true,
    },
    collections: ["subscriptions", "playlists", "liked"],
  },
  {
    id: "vid-jwst-infrared",
    title: "How James Webb Captures Deep Infrared Galaxies Across Cosmic Time",
    description:
      "Why do distant galaxies shift out of visible light into deep infrared—and how do eighteen gold-coated beryllium mirror segments resolve light from 13 billion years ago?\n\nExplore the optics, cryogenic cooling architecture at Lagrange Point L2, and multi-band spectral reconstruction.",
    thumbnailUrl: "/thumbnails/jwst-infrared.svg",
    thumbnailAlt: "Golden hexagonal space telescope mirror array against a cosmic nebula",
    duration: "31:09",
    viewsCount: 1240000,
    viewsLabel: "1.2M views",
    likesCount: 64300,
    publishedAt: "2026-12-01T11:00:00Z",
    uploadedLabel: "1 week ago",
    category: "Science",
    tags: ["space", "astronomy", "jwst", "physics", "documentary"],
    channel: {
      id: "ch-orbit",
      name: "Orbit Science",
      handle: "@orbitscience",
      avatarInitials: "OS",
      avatarGradient: "from-amber-400 to-violet-600",
      subscribersLabel: "1.9M subscribers",
      verified: true,
    },
    collections: ["history", "liked"],
  },
  {
    id: "vid-lofi-live",
    title: "Late Night Deep Focus Radio — Ambient Synth & Rain [24/7 Stream]",
    description:
      "Continuous low-noise ambient synthesis, warm tape saturation, and subtle rain textures mixed for late-night coding, reading, and deep study sessions.",
    thumbnailUrl: "/thumbnails/lofi-focus-live.svg",
    thumbnailAlt: "Rainy studio window at night with warm desk lamp and equalizer bars",
    duration: "LIVE",
    viewsCount: 14800,
    viewsLabel: "14.8K watching",
    likesCount: 9400,
    publishedAt: "2026-12-10T00:00:00Z",
    uploadedLabel: "Started 6h ago",
    category: "Live",
    tags: ["live", "lofi", "ambient", "study", "focus", "music"],
    isLive: true,
    channel: {
      id: "ch-nocturne",
      name: "Nocturne Waves",
      handle: "@nocturnewaves",
      avatarInitials: "NW",
      avatarGradient: "from-rose-500 to-indigo-600",
      subscribersLabel: "720K subscribers",
      verified: true,
    },
    collections: ["subscriptions", "playlists"],
  },
  {
    id: "vid-analog-synth",
    title: "Scoring Sci-Fi Atmospheres Using Modular Analog Synthesizers",
    description:
      "Patch-by-patch breakdown of building evolving cinematic pads using dual analog oscillators, spring reverbs, and tape delay feedback loops.",
    thumbnailUrl: "/thumbnails/analog-synth.svg",
    thumbnailAlt: "Glowing modular synthesizer audio waveforms and control knobs",
    duration: "19:52",
    viewsCount: 86500,
    viewsLabel: "86K views",
    likesCount: 5120,
    publishedAt: "2026-11-28T19:00:00Z",
    uploadedLabel: "2 weeks ago",
    category: "Music",
    tags: ["synth", "sound design", "audio", "production"],
    channel: {
      id: "ch-freq",
      name: "FreqLab Audio",
      handle: "@freqlab",
      avatarInitials: "FL",
      avatarGradient: "from-rose-400 to-amber-400",
      subscribersLabel: "142K subscribers",
      verified: false,
    },
    collections: ["playlists"],
  },
  {
    id: "vid-cyber-drift",
    title: "Neon Horizon 2099: Ray-Traced Cityscapes at 120 FPS Showcase",
    description:
      "Testing path-traced reflections, volumetric fog, and frame-pacing consistency across rain-slicked neon districts in Neon Horizon 2099.",
    thumbnailUrl: "/thumbnails/cyber-drift.svg",
    thumbnailAlt: "Retro-futuristic neon horizon grid with dark skyline silhouette",
    duration: "14:27",
    viewsCount: 643000,
    viewsLabel: "643K views",
    likesCount: 29800,
    publishedAt: "2026-12-05T16:00:00Z",
    uploadedLabel: "5 days ago",
    category: "Gaming",
    tags: ["gaming", "ray tracing", "graphics", "showcase", "4k"],
    channel: {
      id: "ch-pixelpulse",
      name: "PixelPulse",
      handle: "@pixelpulse",
      avatarInitials: "PP",
      avatarGradient: "from-cyan-400 to-fuchsia-500",
      subscribersLabel: "890K subscribers",
      verified: true,
    },
    collections: ["history"],
  },
  {
    id: "vid-silicon-chips",
    title: "Inside Next-Gen 2nm Silicon: How Modern Neural Engines Work",
    description:
      "From gate-all-around nanosheet transistors to unified memory bandwidth—how modern silicon balances matrix math throughput with mobile thermal budgets.",
    thumbnailUrl: "/thumbnails/silicon-chips.svg",
    thumbnailAlt: "Detailed silicon microprocessor die layout with glowing logic cores",
    duration: "27:34",
    viewsCount: 930000,
    viewsLabel: "930K views",
    likesCount: 41500,
    publishedAt: "2026-11-25T15:00:00Z",
    uploadedLabel: "2 weeks ago",
    category: "Technology",
    tags: ["hardware", "semiconductors", "ai", "chips", "engineering"],
    channel: {
      id: "ch-silicon",
      name: "Silicon Deep Dive",
      handle: "@silicondeepdive",
      avatarInitials: "SD",
      avatarGradient: "from-indigo-500 to-emerald-400",
      subscribersLabel: "1.1M subscribers",
      verified: true,
    },
    collections: ["subscriptions", "history", "liked"],
  },
  {
    id: "vid-late-night-pod",
    title: "The Future of Independent Creator Platforms — Ep. 142",
    description:
      "A candid conversation on creator sustainability, discovery algorithms, small-team engineering, and building media products that respect viewers' attention.",
    thumbnailUrl: "/thumbnails/late-night-pod.svg",
    thumbnailAlt: "Studio condenser microphone bathed in warm amber acoustic rings",
    duration: "58:12",
    viewsCount: 54200,
    viewsLabel: "54K views",
    likesCount: 3180,
    publishedAt: "2026-12-03T12:00:00Z",
    uploadedLabel: "1 week ago",
    category: "Podcasts",
    tags: ["podcast", "creators", "product", "interview"],
    channel: {
      id: "ch-signal",
      name: "Signal & Noise",
      handle: "@signalnoise",
      avatarInitials: "SN",
      avatarGradient: "from-amber-500 to-orange-600",
      subscribersLabel: "96K subscribers",
      verified: false,
    },
    collections: ["history"],
  },
  {
    id: "vid-nordic-cinema",
    title: "Anamorphic Color Grading in Low-Light Mountain Cinematography",
    description:
      "How to preserve shadow detail in twilight landscapes, balance tungsten highlights against cool arctic blues, and craft filmic halation without crushing blacks.",
    thumbnailUrl: "/thumbnails/nordic-cinema.svg",
    thumbnailAlt: "Cinematic letterboxed twilight mountain range with rule-of-thirds overlay",
    duration: "22:06",
    viewsCount: 315000,
    viewsLabel: "315K views",
    likesCount: 16900,
    publishedAt: "2026-11-18T10:00:00Z",
    uploadedLabel: "3 weeks ago",
    category: "Film",
    tags: ["cinematography", "film", "color grading", "camera"],
    channel: {
      id: "ch-framezero",
      name: "FrameZero",
      handle: "@framezero",
      avatarInitials: "FZ",
      avatarGradient: "from-sky-500 to-orange-400",
      subscribersLabel: "530K subscribers",
      verified: true,
    },
    collections: ["playlists", "liked"],
  },
  {
    id: "vid-react-compiler",
    title: "Understanding React 19 Compiler Optimizations Without Guesswork",
    description:
      "See how React's compiler analyzes component data flow at build time to insert fine-grained memoization—and where clean state boundaries still matter most.",
    thumbnailUrl: "/thumbnails/react-compiler.svg",
    thumbnailAlt: "Abstract syntax tree nodes glowing in emerald and cyan",
    duration: "18:15",
    viewsCount: 289000,
    viewsLabel: "289K views",
    likesCount: 14700,
    publishedAt: "2026-12-07T09:00:00Z",
    uploadedLabel: "3 days ago",
    category: "Coding",
    tags: ["react", "compiler", "frontend", "javascript", "performance"],
    channel: {
      id: "ch-bytecraft",
      name: "ByteCraft",
      handle: "@bytecraft",
      avatarInitials: "BC",
      avatarGradient: "from-indigo-500 to-cyan-400",
      subscribersLabel: "485K subscribers",
      verified: true,
    },
    collections: ["subscriptions", "playlists"],
  },
  {
    id: "vid-spatial-short",
    title: "60-Second Breakdown: How Spatial Audio Tricks Your Brain",
    description:
      "A quick visual explanation of interaural time differences and head-related transfer functions (HRTFs) that let stereo headphones place sound behind you.",
    thumbnailUrl: "/thumbnails/spatial-audio-short.svg",
    thumbnailAlt: "Concentric glowing cyan acoustic waves around a central play sphere",
    duration: "00:58",
    viewsCount: 740000,
    viewsLabel: "740K views",
    likesCount: 38200,
    publishedAt: "2026-12-09T17:00:00Z",
    uploadedLabel: "1 day ago",
    category: "Technology",
    tags: ["shorts", "audio", "spatial", "tech"],
    isShort: true,
    channel: {
      id: "ch-freq",
      name: "FreqLab Audio",
      handle: "@freqlab",
      avatarInitials: "FL",
      avatarGradient: "from-rose-400 to-amber-400",
      subscribersLabel: "142K subscribers",
      verified: false,
    },
    collections: ["shorts", "liked"],
  },
  {
    id: "vid-indie-devlog",
    title: "Building Procedural Voxel Worlds in Under 60 Seconds",
    description:
      "Rapid devlog showing chunk meshing, greedy face culling, and ambient occlusion tricks for crisp 60 FPS voxel worlds.",
    thumbnailUrl: "/thumbnails/indie-devlog.svg",
    thumbnailAlt: "Isometric teal and indigo voxel terrain cubes",
    duration: "00:51",
    viewsCount: 512000,
    viewsLabel: "512K views",
    likesCount: 24900,
    publishedAt: "2026-12-09T10:30:00Z",
    uploadedLabel: "1 day ago",
    category: "Gaming",
    tags: ["shorts", "gamedev", "voxel", "shaders", "indie"],
    isShort: true,
    channel: {
      id: "ch-pixelpulse",
      name: "PixelPulse",
      handle: "@pixelpulse",
      avatarInitials: "PP",
      avatarGradient: "from-cyan-400 to-fuchsia-500",
      subscribersLabel: "890K subscribers",
      verified: true,
    },
    collections: ["shorts", "subscriptions"],
  },
];

const DEFAULT_COMMENTS: readonly Omit<VideoComment, "id" | "videoId">[] = [
  {
    authorName: "Aarav Mehta",
    authorHandle: "@aarav.dev",
    authorInitials: "AM",
    authorGradient: "from-indigo-500 to-blue-500",
    content:
      "The breakdown around the halfway mark clarified so many subtle edge cases I've run into in production. Super crisp pacing!",
    publishedLabel: "1 day ago",
    likesCount: 148,
    isPinned: true,
  },
  {
    authorName: "Elena Rostova",
    authorHandle: "@elenarostova",
    authorInitials: "ER",
    authorGradient: "from-emerald-500 to-teal-400",
    content:
      "Love the dark visual diagrams—it makes complex architecture feel approachable without dumbing down the trade-offs.",
    publishedLabel: "18 hours ago",
    likesCount: 64,
  },
  {
    authorName: "Marcus Chen",
    authorHandle: "@mchen_builds",
    authorInitials: "MC",
    authorGradient: "from-amber-500 to-rose-500",
    content:
      "Bookmarking this to my team's playlist. Would love a follow-up deep dive covering observability and real-world metrics.",
    publishedLabel: "9 hours ago",
    likesCount: 29,
  },
  {
    authorName: "Sofia Lindqvist",
    authorHandle: "@sofialind",
    authorInitials: "SL",
    authorGradient: "from-fuchsia-500 to-purple-500",
    content:
      "The attention to detail here is unmatched. Subscribed immediately after seeing how cleanly everything fits together.",
    publishedLabel: "4 hours ago",
    likesCount: 17,
  },
];

const VIDEO_SPECIFIC_COMMENTS: Readonly<
  Record<string, readonly Omit<VideoComment, "id" | "videoId">[]>
> = {
  "vid-edge-apis": [
    {
      authorName: "Kiran Rao",
      authorHandle: "@kiran_ts",
      authorInitials: "KR",
      authorGradient: "from-cyan-500 to-indigo-500",
      content:
        "Switched our cache-control strategy after watching this and p95 latency dropped from 180ms to 38ms across EU regions.",
      publishedLabel: "1 day ago",
      likesCount: 312,
      isPinned: true,
    },
    ...DEFAULT_COMMENTS.slice(1),
  ],
  "vid-ui-motion": [
    {
      authorName: "Maya Lin",
      authorHandle: "@mayalin_ux",
      authorInitials: "ML",
      authorGradient: "from-pink-500 to-indigo-500",
      content:
        "Mentioning prefers-reduced-motion right alongside bezier curves is something every frontend tutorial should do.",
      publishedLabel: "2 days ago",
      likesCount: 204,
      isPinned: true,
    },
    ...DEFAULT_COMMENTS.slice(1),
  ],
};

export function getVideoById(id: string): Video | undefined {
  return MOCK_VIDEOS.find((video) => video.id === id);
}

export function getRecommendedVideos(
  currentVideo: Video,
  limit = 8,
): readonly Video[] {
  const others = MOCK_VIDEOS.filter((video) => video.id !== currentVideo.id);

  // Prioritize same-category or same-channel videos while keeping deterministic order
  const sorted = [...others].sort((a, b) => {
    const scoreA =
      (a.category === currentVideo.category ? 2 : 0) +
      (a.channel.id === currentVideo.channel.id ? 1 : 0);
    const scoreB =
      (b.category === currentVideo.category ? 2 : 0) +
      (b.channel.id === currentVideo.channel.id ? 1 : 0);
    return scoreB - scoreA;
  });

  return sorted.slice(0, limit);
}

export function getCommentsForVideo(videoId: string): readonly VideoComment[] {
  const baseComments = VIDEO_SPECIFIC_COMMENTS[videoId] ?? DEFAULT_COMMENTS;
  return baseComments.map((comment, index) => ({
    ...comment,
    id: `${videoId}-comment-${index + 1}`,
    videoId,
  }));
}

export function searchVideos(
  query: string,
  videos: readonly Video[] = MOCK_VIDEOS,
): readonly Video[] {
  return filterAndRankVideos(query, videos);
}

export function getSearchSuggestions(
  query: string,
  videos: readonly Video[] = MOCK_VIDEOS,
  limit = 6,
): readonly Video[] {
  return getRankedSuggestions(query, videos, limit);
}

export function getUniqueChannels(
  videos: readonly Video[] = MOCK_VIDEOS,
): readonly Channel[] {
  const seen = new Map<string, Channel>();
  for (const video of videos) {
    if (!seen.has(video.channel.id)) {
      seen.set(video.channel.id, video.channel);
    }
  }
  return Array.from(seen.values());
}
