"use client";

import Image from "next/image";
import Link from "next/link";
import { useMemo, useState, type FormEvent } from "react";
import {
  ArrowLeftIcon,
  CloseIcon,
  EditIcon,
  GlobeIcon,
  LockIcon,
  PlaylistsIcon,
  PlusIcon,
} from "@/components/icons/Icons";
import { useUserLibrary } from "@/components/providers/UserLibraryProvider";
import { VideoGrid } from "@/components/video/VideoGrid";
import type { PlaylistVisibility } from "@/types/user";
import type { Video } from "@/types/video";

export interface PlaylistDetailViewProps {
  playlistId: string;
  allVideos: readonly Video[];
}

export function PlaylistDetailView({
  playlistId,
  allVideos,
}: PlaylistDetailViewProps) {
  const {
    state,
    updatePlaylist,
    addVideoToPlaylist,
    removeVideoFromPlaylist,
  } = useUserLibrary();

  const playlist = useMemo(
    () => state.playlists.find((item) => item.id === playlistId),
    [state.playlists, playlistId],
  );

  const [isEditingMeta, setIsEditingMeta] = useState(false);
  const [isAddPanelOpen, setIsAddPanelOpen] = useState(false);
  const [titleDraft, setTitleDraft] = useState("");
  const [descriptionDraft, setDescriptionDraft] = useState("");
  const [visibilityDraft, setVisibilityDraft] =
    useState<PlaylistVisibility>("public");

  const { playlistVideos, availableVideos } = useMemo(() => {
    if (!playlist) {
      return { playlistVideos: [] as Video[], availableVideos: allVideos };
    }

    const videoById = new Map(allVideos.map((video) => [video.id, video]));
    const inPlaylist = playlist.videoIds
      .map((id) => videoById.get(id))
      .filter((video): video is Video => Boolean(video));

    const includedIds = new Set(playlist.videoIds);
    const notIncluded = allVideos.filter((video) => !includedIds.has(video.id));

    return { playlistVideos: inPlaylist, availableVideos: notIncluded };
  }, [playlist, allVideos]);

  if (!playlist) {
    return (
      <section
        aria-label="Playlist not found"
        className="mx-auto flex max-w-lg flex-col items-center justify-center rounded-2xl border border-border-subtle bg-surface-elevated/60 px-6 py-16 text-center"
      >
        <div className="flex h-14 w-14 items-center justify-center rounded-2xl border border-border-strong bg-surface-card text-accent-secondary">
          <PlaylistsIcon size={24} />
        </div>
        <h1 className="mt-4 text-xl font-bold text-text-primary">
          Playlist not found
        </h1>
        <p className="mt-1.5 text-sm text-text-secondary">
          This playlist may have been deleted or doesn&apos;t exist in your
          library.
        </p>
        <Link
          href="/playlists"
          className="mt-6 inline-flex items-center gap-2 rounded-full bg-accent-primary px-5 py-2 text-sm font-semibold text-white transition-colors hover:bg-accent-primary-hover"
        >
          <ArrowLeftIcon size={15} />
          <span>Back to Playlists</span>
        </Link>
      </section>
    );
  }

  function handleStartEdit() {
    if (!playlist) {
      return;
    }
    setTitleDraft(playlist.title);
    setDescriptionDraft(playlist.description);
    setVisibilityDraft(playlist.visibility);
    setIsEditingMeta(true);
  }

  function handleSaveMeta(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!playlist || !titleDraft.trim()) {
      return;
    }

    updatePlaylist(playlist.id, {
      title: titleDraft,
      description: descriptionDraft,
      visibility: visibilityDraft,
    });
    setIsEditingMeta(false);
  }

  return (
    <div className="flex flex-col gap-6">
      <div>
        <Link
          href="/playlists"
          className="inline-flex items-center gap-1.5 text-xs font-medium text-text-secondary transition-colors hover:text-text-primary"
        >
          <ArrowLeftIcon size={14} />
          <span>All Playlists</span>
        </Link>
      </div>

      {/* Playlist Header */}
      <section className="rounded-2xl border border-border-subtle bg-surface-elevated/70 p-6">
        <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-start">
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-2">
              <span className="tabular-meta inline-flex items-center gap-1.5 rounded-full border border-border-subtle bg-surface-card px-2.5 py-0.5 text-xs font-medium text-text-secondary">
                {playlist.visibility === "private" ? (
                  <>
                    <LockIcon size={12} />
                    <span>Private</span>
                  </>
                ) : (
                  <>
                    <GlobeIcon size={12} className="text-accent-secondary" />
                    <span>Public</span>
                  </>
                )}
              </span>

              <span className="tabular-meta text-xs text-text-muted">
                {playlistVideos.length}{" "}
                {playlistVideos.length === 1 ? "video" : "videos"}
              </span>
            </div>

            <h1 className="mt-2.5 text-2xl font-bold tracking-tight text-text-primary">
              {playlist.title}
            </h1>
            <p className="mt-1.5 max-w-2xl text-sm leading-relaxed text-text-secondary">
              {playlist.description || "No description added yet."}
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={handleStartEdit}
              className="inline-flex h-9 items-center gap-1.5 rounded-full border border-border-subtle bg-surface-card px-3.5 text-xs font-semibold text-text-primary transition-colors hover:border-border-strong hover:bg-surface-hover"
            >
              <EditIcon size={14} />
              <span>Edit details</span>
            </button>

            <button
              type="button"
              onClick={() => setIsAddPanelOpen((prev) => !prev)}
              className="inline-flex h-9 items-center gap-1.5 rounded-full bg-accent-primary px-4 text-xs font-semibold text-white transition-colors hover:bg-accent-primary-hover active:scale-95"
            >
              <PlusIcon size={14} />
              <span>{isAddPanelOpen ? "Done adding" : "Add videos"}</span>
            </button>
          </div>
        </div>

        {/* Inline Edit Playlist Details */}
        {isEditingMeta ? (
          <form
            onSubmit={handleSaveMeta}
            className="mt-5 border-t border-border-subtle pt-5"
          >
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div>
                <label
                  htmlFor="edit-playlist-title"
                  className="block text-xs font-semibold text-text-secondary"
                >
                  Playlist title
                </label>
                <input
                  id="edit-playlist-title"
                  type="text"
                  required
                  maxLength={80}
                  value={titleDraft}
                  onChange={(e) => setTitleDraft(e.target.value)}
                  className="mt-1.5 h-10 w-full rounded-xl border border-border-subtle bg-surface-base px-3.5 text-sm text-text-primary focus:border-accent-primary focus:outline-none"
                />
              </div>

              <div>
                <span className="block text-xs font-semibold text-text-secondary">
                  Visibility
                </span>
                <div className="mt-1.5 grid grid-cols-2 gap-2">
                  <button
                    type="button"
                    aria-pressed={visibilityDraft === "public"}
                    onClick={() => setVisibilityDraft("public")}
                    className={`inline-flex h-10 items-center justify-center gap-1.5 rounded-xl border text-xs font-semibold transition-colors ${
                      visibilityDraft === "public"
                        ? "border-accent-primary bg-surface-active text-text-primary"
                        : "border-border-subtle bg-surface-base text-text-secondary hover:bg-surface-hover"
                    }`}
                  >
                    <GlobeIcon size={14} />
                    <span>Public</span>
                  </button>
                  <button
                    type="button"
                    aria-pressed={visibilityDraft === "private"}
                    onClick={() => setVisibilityDraft("private")}
                    className={`inline-flex h-10 items-center justify-center gap-1.5 rounded-xl border text-xs font-semibold transition-colors ${
                      visibilityDraft === "private"
                        ? "border-accent-primary bg-surface-active text-text-primary"
                        : "border-border-subtle bg-surface-base text-text-secondary hover:bg-surface-hover"
                    }`}
                  >
                    <LockIcon size={14} />
                    <span>Private</span>
                  </button>
                </div>
              </div>
            </div>

            <div className="mt-4">
              <label
                htmlFor="edit-playlist-desc"
                className="block text-xs font-semibold text-text-secondary"
              >
                Description
              </label>
              <textarea
                id="edit-playlist-desc"
                rows={2}
                maxLength={240}
                value={descriptionDraft}
                onChange={(e) => setDescriptionDraft(e.target.value)}
                className="mt-1.5 w-full rounded-xl border border-border-subtle bg-surface-base p-3.5 text-sm text-text-primary focus:border-accent-primary focus:outline-none"
              />
            </div>

            <div className="mt-4 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setIsEditingMeta(false)}
                className="rounded-full px-4 py-1.5 text-xs font-semibold text-text-secondary hover:bg-surface-hover hover:text-text-primary"
              >
                Cancel
              </button>
              <button
                type="submit"
                className="rounded-full bg-accent-primary px-4 py-1.5 text-xs font-semibold text-white hover:bg-accent-primary-hover"
              >
                Save changes
              </button>
            </div>
          </form>
        ) : null}
      </section>

      {/* Add Videos Picker */}
      {isAddPanelOpen ? (
        <section
          aria-label="Add videos to playlist"
          className="rounded-2xl border border-border-strong bg-surface-card/75 p-5"
        >
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-semibold text-text-primary">
              Add Videos from Catalog
            </h2>
            <span className="tabular-meta text-xs text-text-muted">
              {availableVideos.length} available
            </span>
          </div>

          {availableVideos.length === 0 ? (
            <p className="mt-3 text-xs text-text-secondary">
              Every video in the catalog is already in this playlist.
            </p>
          ) : (
            <div className="mt-4 grid grid-cols-1 gap-3 md:grid-cols-2">
              {availableVideos.map((video) => (
                <div
                  key={video.id}
                  className="flex items-center justify-between gap-3 rounded-xl border border-border-subtle bg-surface-elevated/70 p-2.5"
                >
                  <div className="flex min-w-0 items-center gap-3">
                    <div className="relative aspect-video w-20 shrink-0 overflow-hidden rounded-md bg-surface-card">
                      <Image
                        src={video.thumbnailUrl}
                        alt=""
                        fill
                        unoptimized={video.thumbnailUrl.endsWith(".svg")}
                        sizes="80px"
                        className="object-cover"
                      />
                    </div>
                    <div className="min-w-0">
                      <p className="line-clamp-1 text-xs font-semibold text-text-primary">
                        {video.title}
                      </p>
                      <p className="mt-0.5 truncate text-[11px] text-text-secondary">
                        {video.channel.name}
                      </p>
                    </div>
                  </div>

                  <button
                    type="button"
                    onClick={() => addVideoToPlaylist(playlist.id, video.id)}
                    className="inline-flex h-8 shrink-0 items-center gap-1 rounded-full bg-surface-active px-3 text-xs font-semibold text-text-primary transition-colors hover:bg-accent-primary hover:text-white"
                  >
                    <PlusIcon size={13} />
                    <span>Add</span>
                  </button>
                </div>
              ))}
            </div>
          )}
        </section>
      ) : null}

      {/* Playlist Videos or Empty Playlist State */}
      {playlistVideos.length === 0 ? (
        <section
          aria-label="Empty playlist"
          className="flex flex-col items-center justify-center rounded-2xl border border-dashed border-border-strong bg-surface-elevated/40 px-6 py-16 text-center"
        >
          <div className="flex h-14 w-14 items-center justify-center rounded-2xl border border-border-subtle bg-surface-card text-text-secondary">
            <PlaylistsIcon size={24} />
          </div>
          <h2 className="mt-4 text-lg font-semibold text-text-primary">
            This playlist has no videos yet
          </h2>
          <p className="mt-1.5 max-w-md text-sm text-text-secondary">
            Add videos right here or use the Save button on any video watch
            page.
          </p>
          <button
            type="button"
            onClick={() => setIsAddPanelOpen(true)}
            className="mt-6 inline-flex items-center gap-2 rounded-full bg-accent-primary px-5 py-2 text-sm font-semibold text-white transition-colors hover:bg-accent-primary-hover active:scale-95"
          >
            <PlusIcon size={16} />
            <span>Add videos</span>
          </button>
        </section>
      ) : (
        <VideoGrid
          videos={playlistVideos}
          renderItemFooter={(video) => (
            <div className="flex items-center justify-between gap-2 text-xs">
              <span className="tabular-meta text-text-muted">
                {video.category}
              </span>

              <button
                type="button"
                onClick={() => removeVideoFromPlaylist(playlist.id, video.id)}
                aria-label={`Remove ${video.title} from ${playlist.title}`}
                className="inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-xs font-medium text-text-secondary transition-colors hover:bg-surface-hover hover:text-rose-300"
              >
                <CloseIcon size={13} />
                <span>Remove</span>
              </button>
            </div>
          )}
        />
      )}
    </div>
  );
}
