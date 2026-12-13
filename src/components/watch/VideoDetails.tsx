"use client";

import Image from "next/image";
import Link from "next/link";
import { useEffect, useRef, useState, type FormEvent } from "react";
import {
  BookmarkPlusIcon,
  CheckIcon,
  GlobeIcon,
  LikedVideosIcon,
  LockIcon,
  PlusIcon,
  ShareIcon,
  ThumbsDownIcon,
  VerifiedIcon,
} from "@/components/icons/Icons";
import { useUserLibrary } from "@/components/providers/UserLibraryProvider";
import type { PlaylistVisibility } from "@/types/user";
import type { Video } from "@/types/video";

export interface VideoDetailsProps {
  video: Video;
}

function formatCompactCount(count: number): string {
  if (count >= 1_000_000) {
    return `${(count / 1_000_000).toFixed(1).replace(/\.0$/, "")}M`;
  }
  if (count >= 1_000) {
    return `${(count / 1_000).toFixed(1).replace(/\.0$/, "")}K`;
  }
  return String(count);
}

export function VideoDetails({ video }: VideoDetailsProps) {
  const {
    state,
    isSubscribed: checkSubscribed,
    toggleSubscription,
    isLiked: checkLiked,
    isDisliked: checkDisliked,
    toggleLike,
    toggleDislike,
    toggleVideoInPlaylist,
    createPlaylist,
  } = useUserLibrary();

  const playlistMenuRef = useRef<HTMLDivElement>(null);

  const [isDescriptionExpanded, setIsDescriptionExpanded] = useState(false);
  const [shareCopied, setShareCopied] = useState(false);
  const [isSaveOpen, setIsSaveOpen] = useState(false);
  const [newPlaylistTitle, setNewPlaylistTitle] = useState("");
  const [newPlaylistVisibility, setNewPlaylistVisibility] =
    useState<PlaylistVisibility>("public");

  const liked = checkLiked(video.id);
  const disliked = checkDisliked(video.id);
  const subscribed = checkSubscribed(video.channel.id);

  useEffect(() => {
    if (!shareCopied) {
      return;
    }

    const timer = window.setTimeout(() => {
      setShareCopied(false);
    }, 2000);

    return () => {
      window.clearTimeout(timer);
    };
  }, [shareCopied]);

  useEffect(() => {
    if (!isSaveOpen) {
      return;
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setIsSaveOpen(false);
      }
    }

    function handlePointerDown(event: MouseEvent) {
      if (
        playlistMenuRef.current &&
        !playlistMenuRef.current.contains(event.target as Node)
      ) {
        setIsSaveOpen(false);
      }
    }

    window.addEventListener("keydown", handleKeyDown);
    document.addEventListener("mousedown", handlePointerDown);
    return () => {
      window.removeEventListener("keydown", handleKeyDown);
      document.removeEventListener("mousedown", handlePointerDown);
    };
  }, [isSaveOpen]);

  const initiallyLikedInMock = video.collections?.includes("liked") ?? false;
  const baseLikesWithoutUser = initiallyLikedInMock
    ? Math.max(0, video.likesCount - 1)
    : video.likesCount;

  const displayedLikes = baseLikesWithoutUser + (liked ? 1 : 0);

  async function handleShare() {
    try {
      await navigator.clipboard.writeText(window.location.href);
    } catch {
      // Clipboard API may be restricted in non-HTTPS contexts; still surface UI confirmation.
    }
    setShareCopied(true);
  }

  function handleQuickCreatePlaylist(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!newPlaylistTitle.trim()) {
      return;
    }

    createPlaylist({
      title: newPlaylistTitle,
      description: "",
      visibility: newPlaylistVisibility,
      initialVideoId: video.id,
    });
    setNewPlaylistTitle("");
  }

  const savedInCount = state.playlists.filter((playlist) =>
    playlist.videoIds.includes(video.id),
  ).length;

  return (
    <section aria-label="Video details" className="mt-4 flex flex-col gap-4">
      <h1 className="text-xl leading-snug font-bold tracking-tight text-text-primary sm:text-2xl">
        {video.title}
      </h1>

      {/* Channel Info + Action Controls Row */}
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        {/* Channel + Subscribe */}
        <div className="flex flex-wrap items-center gap-3.5">
          {video.channel.avatarUrl ? (
            <div className="relative h-11 w-11 shrink-0 overflow-hidden rounded-full border border-border-subtle bg-surface-card">
              <Image
                src={video.channel.avatarUrl}
                alt={video.channel.name}
                fill
                sizes="44px"
                className="object-cover"
              />
            </div>
          ) : (
            <div
              aria-hidden="true"
              className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-gradient-to-br ${video.channel.avatarGradient} text-sm font-bold text-white shadow-sm`}
            >
              {video.channel.avatarInitials}
            </div>
          )}

          <div className="min-w-0">
            <div className="flex items-center gap-1.5">
              <span className="truncate text-base font-semibold text-text-primary">
                {video.channel.name}
              </span>
              {video.channel.verified ? (
                <VerifiedIcon
                  size={15}
                  className="text-accent-secondary"
                  title="Verified channel"
                />
              ) : null}
            </div>
            <p className="tabular-meta text-xs text-text-secondary">
              {video.channel.subscribersLabel}
            </p>
          </div>

          <button
            type="button"
            aria-pressed={subscribed}
            onClick={() => toggleSubscription(video.channel.id)}
            className={`ml-1 inline-flex h-10 items-center gap-2 rounded-full px-5 text-sm font-semibold transition-all active:scale-95 ${
              subscribed
                ? "border border-border-strong bg-surface-card text-text-primary hover:bg-surface-hover"
                : "bg-text-primary text-surface-base hover:bg-white"
            }`}
          >
            {subscribed ? (
              <>
                <CheckIcon size={16} className="text-accent-secondary" />
                <span>Subscribed</span>
              </>
            ) : (
              <span>Subscribe</span>
            )}
          </button>
        </div>

        {/* Like / Dislike / Save / Share Actions */}
        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex items-center overflow-hidden rounded-full border border-border-subtle bg-surface-card">
            <button
              type="button"
              aria-pressed={liked}
              aria-label={`Like video (${formatCompactCount(displayedLikes)} likes)`}
              onClick={() => toggleLike(video.id)}
              className={`inline-flex h-10 items-center gap-2 px-4 text-sm font-medium transition-colors ${
                liked
                  ? "bg-surface-active text-accent-secondary"
                  : "text-text-primary hover:bg-surface-hover"
              }`}
            >
              <LikedVideosIcon
                size={18}
                filled={liked}
                className={liked ? "text-accent-secondary" : "text-current"}
              />
              <span className="tabular-meta">
                {formatCompactCount(displayedLikes)}
              </span>
            </button>

            <span aria-hidden="true" className="h-5 w-px bg-border-subtle" />

            <button
              type="button"
              aria-pressed={disliked}
              aria-label="Dislike video"
              onClick={() => toggleDislike(video.id)}
              className={`inline-flex h-10 items-center px-3.5 transition-colors ${
                disliked
                  ? "bg-surface-active text-rose-400"
                  : "text-text-secondary hover:bg-surface-hover hover:text-text-primary"
              }`}
            >
              <ThumbsDownIcon size={18} filled={disliked} />
            </button>
          </div>

          {/* Save to Playlist Popover */}
          <div ref={playlistMenuRef} className="relative">
            <button
              type="button"
              aria-expanded={isSaveOpen}
              aria-haspopup="dialog"
              onClick={() => setIsSaveOpen((prev) => !prev)}
              className={`inline-flex h-10 items-center gap-2 rounded-full border px-4 text-sm font-medium transition-colors active:scale-95 ${
                savedInCount > 0
                  ? "border-accent-primary/40 bg-surface-active text-accent-secondary"
                  : "border-border-subtle bg-surface-card text-text-primary hover:border-border-strong hover:bg-surface-hover"
              }`}
            >
              <BookmarkPlusIcon size={17} />
              <span>{savedInCount > 0 ? `Saved (${savedInCount})` : "Save"}</span>
            </button>

            {isSaveOpen ? (
              <div
                role="dialog"
                aria-label="Save video to playlist"
                className="absolute right-0 bottom-12 z-40 w-72 max-w-[calc(100vw-2rem)] rounded-2xl border border-border-strong bg-surface-card p-3.5 shadow-2xl shadow-black/80 sm:top-12 sm:bottom-auto"
              >
                <div className="flex items-center justify-between border-b border-border-subtle pb-2.5">
                  <span className="text-sm font-semibold text-text-primary">
                    Save to playlist
                  </span>
                  <Link
                    href="/playlists"
                    onClick={() => setIsSaveOpen(false)}
                    className="text-xs font-medium text-accent-secondary hover:underline"
                  >
                    Manage
                  </Link>
                </div>

                <ul className="mt-2.5 max-h-48 space-y-1 overflow-y-auto">
                  {state.playlists.length === 0 ? (
                    <li className="py-2 text-xs text-text-muted">
                      No playlists yet. Create one below.
                    </li>
                  ) : (
                    state.playlists.map((playlist) => {
                      const checked = playlist.videoIds.includes(video.id);
                      return (
                        <li key={playlist.id}>
                          <button
                            type="button"
                            role="checkbox"
                            aria-checked={checked}
                            onClick={() =>
                              toggleVideoInPlaylist(playlist.id, video.id)
                            }
                            className="flex w-full items-center justify-between gap-2 rounded-lg px-2.5 py-2 text-left text-xs transition-colors hover:bg-surface-hover"
                          >
                            <span className="flex min-w-0 items-center gap-2.5">
                              <span
                                aria-hidden="true"
                                className={`flex h-4 w-4 shrink-0 items-center justify-center rounded border ${
                                  checked
                                    ? "border-accent-primary bg-accent-primary text-white"
                                    : "border-border-strong bg-surface-base"
                                }`}
                              >
                                {checked ? <CheckIcon size={11} /> : null}
                              </span>
                              <span className="truncate font-medium text-text-primary">
                                {playlist.title}
                              </span>
                            </span>

                            {playlist.visibility === "private" ? (
                              <LockIcon
                                size={12}
                                className="shrink-0 text-text-muted"
                              />
                            ) : (
                              <GlobeIcon
                                size={12}
                                className="shrink-0 text-text-muted"
                              />
                            )}
                          </button>
                        </li>
                      );
                    })
                  )}
                </ul>

                <form
                  onSubmit={handleQuickCreatePlaylist}
                  className="mt-3 border-t border-border-subtle pt-3"
                >
                  <label
                    htmlFor={`quick-pl-${video.id}`}
                    className="sr-only"
                  >
                    New playlist title
                  </label>
                  <input
                    id={`quick-pl-${video.id}`}
                    type="text"
                    maxLength={80}
                    value={newPlaylistTitle}
                    onChange={(e) => setNewPlaylistTitle(e.target.value)}
                    placeholder="New playlist name..."
                    className="h-9 w-full rounded-lg border border-border-subtle bg-surface-base px-3 text-xs text-text-primary placeholder:text-text-muted focus:border-accent-primary focus:outline-none"
                  />
                  <div className="mt-2 flex items-center justify-between gap-2">
                    <button
                      type="button"
                      onClick={() =>
                        setNewPlaylistVisibility((prev) =>
                          prev === "public" ? "private" : "public",
                        )
                      }
                      className="inline-flex items-center gap-1 text-[11px] font-medium text-text-secondary hover:text-text-primary"
                    >
                      {newPlaylistVisibility === "private" ? (
                        <>
                          <LockIcon size={11} />
                          <span>Private</span>
                        </>
                      ) : (
                        <>
                          <GlobeIcon size={11} />
                          <span>Public</span>
                        </>
                      )}
                    </button>

                    <button
                      type="submit"
                      disabled={!newPlaylistTitle.trim()}
                      className="inline-flex items-center gap-1 rounded-full bg-accent-primary px-3 py-1 text-xs font-semibold text-white transition-colors hover:bg-accent-primary-hover disabled:cursor-not-allowed disabled:bg-surface-elevated disabled:text-text-muted"
                    >
                      <PlusIcon size={12} />
                      <span>Create</span>
                    </button>
                  </div>
                </form>
              </div>
            ) : null}
          </div>

          <button
            type="button"
            onClick={handleShare}
            className="inline-flex h-10 items-center gap-2 rounded-full border border-border-subtle bg-surface-card px-4 text-sm font-medium text-text-primary transition-colors hover:border-border-strong hover:bg-surface-hover active:scale-95"
          >
            {shareCopied ? (
              <>
                <CheckIcon size={17} className="text-accent-secondary" />
                <span className="text-accent-secondary">Copied link</span>
              </>
            ) : (
              <>
                <ShareIcon size={17} />
                <span>Share</span>
              </>
            )}
          </button>
        </div>
      </div>

      {/* Description Box */}
      <div className="rounded-2xl border border-border-subtle bg-surface-card/80 p-4 transition-colors hover:border-border-strong">
        <div className="flex flex-wrap items-center gap-2 text-xs font-semibold text-text-primary">
          <span className="tabular-meta">{video.viewsLabel}</span>
          <span aria-hidden="true" className="text-text-muted">
            •
          </span>
          <span>{video.uploadedLabel}</span>
          <span className="rounded-full border border-border-subtle bg-surface-elevated px-2.5 py-0.5 text-[11px] font-medium text-accent-secondary">
            {video.category}
          </span>
        </div>

        <p
          className={`mt-2.5 whitespace-pre-line text-sm leading-relaxed text-text-secondary ${
            isDescriptionExpanded ? "" : "line-clamp-3"
          }`}
        >
          {video.description}
        </p>

        {isDescriptionExpanded ? (
          <div className="mt-3 flex flex-wrap gap-2">
            {video.tags.map((tag) => (
              <span
                key={tag}
                className="tabular-meta rounded-md bg-surface-elevated px-2 py-0.5 text-xs text-text-muted"
              >
                #{tag}
              </span>
            ))}
          </div>
        ) : null}

        <button
          type="button"
          onClick={() => setIsDescriptionExpanded((prev) => !prev)}
          className="mt-2 text-xs font-semibold text-text-primary transition-colors hover:text-accent-secondary"
        >
          {isDescriptionExpanded ? "Show less" : "Show more"}
        </button>
      </div>
    </section>
  );
}
