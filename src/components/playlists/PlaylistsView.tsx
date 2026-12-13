"use client";

import Image from "next/image";
import Link from "next/link";
import { useMemo, useState, type FormEvent } from "react";
import {
  GlobeIcon,
  LockIcon,
  PlaylistsIcon,
  PlusIcon,
  TrashIcon,
} from "@/components/icons/Icons";
import { useUserLibrary } from "@/components/providers/UserLibraryProvider";
import type { PlaylistVisibility } from "@/types/user";
import type { Video } from "@/types/video";

export interface PlaylistsViewProps {
  videos: readonly Video[];
}

export function PlaylistsView({ videos }: PlaylistsViewProps) {
  const { state, createPlaylist, deletePlaylist } = useUserLibrary();
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [visibility, setVisibility] = useState<PlaylistVisibility>("public");

  const videoById = useMemo(
    () => new Map(videos.map((video) => [video.id, video])),
    [videos],
  );

  function handleCreate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!title.trim()) {
      return;
    }

    createPlaylist({
      title,
      description,
      visibility,
    });

    setTitle("");
    setDescription("");
    setVisibility("public");
    setIsCreateOpen(false);
  }

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-border-subtle pb-5">
        <div>
          <p className="tabular-meta text-xs font-semibold tracking-wider text-accent-secondary uppercase">
            Library
          </p>
          <h1 className="mt-1 text-xl font-bold tracking-tight text-text-primary sm:text-2xl">
            Playlists
          </h1>
          <p className="mt-0.5 text-sm text-text-secondary">
            Organize videos into public collections or private study queues.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <span className="tabular-meta rounded-full border border-border-subtle bg-surface-elevated px-3 py-1 text-xs text-text-secondary">
            {state.playlists.length}{" "}
            {state.playlists.length === 1 ? "playlist" : "playlists"}
          </span>

          <button
            type="button"
            onClick={() => setIsCreateOpen((prev) => !prev)}
            className="inline-flex h-9 items-center gap-1.5 rounded-full bg-accent-primary px-4 text-xs font-semibold text-white transition-colors hover:bg-accent-primary-hover active:scale-95"
          >
            <PlusIcon size={15} />
            <span>{isCreateOpen ? "Close form" : "New playlist"}</span>
          </button>
        </div>
      </div>

      {/* Create Playlist Form */}
      {isCreateOpen ? (
        <form
          onSubmit={handleCreate}
          className="rounded-2xl border border-border-strong bg-surface-elevated/80 p-5"
        >
          <h2 className="text-base font-semibold text-text-primary">
            Create New Playlist
          </h2>

          <div className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label
                htmlFor="new-playlist-title"
                className="block text-xs font-semibold text-text-secondary"
              >
                Title
              </label>
              <input
                id="new-playlist-title"
                type="text"
                required
                maxLength={80}
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                placeholder="e.g. TypeScript Deep Dives"
                className="mt-1.5 h-10 w-full rounded-xl border border-border-subtle bg-surface-base px-3.5 text-sm text-text-primary placeholder:text-text-muted focus:border-accent-primary focus:outline-none"
              />
            </div>

            <div>
              <span className="block text-xs font-semibold text-text-secondary">
                Visibility
              </span>
              <div className="mt-1.5 grid grid-cols-2 gap-2">
                <button
                  type="button"
                  aria-pressed={visibility === "public"}
                  onClick={() => setVisibility("public")}
                  className={`inline-flex h-10 items-center justify-center gap-2 rounded-xl border text-xs font-semibold transition-colors ${
                    visibility === "public"
                      ? "border-accent-primary bg-surface-active text-text-primary"
                      : "border-border-subtle bg-surface-base text-text-secondary hover:bg-surface-hover"
                  }`}
                >
                  <GlobeIcon size={15} />
                  <span>Public</span>
                </button>
                <button
                  type="button"
                  aria-pressed={visibility === "private"}
                  onClick={() => setVisibility("private")}
                  className={`inline-flex h-10 items-center justify-center gap-2 rounded-xl border text-xs font-semibold transition-colors ${
                    visibility === "private"
                      ? "border-accent-primary bg-surface-active text-text-primary"
                      : "border-border-subtle bg-surface-base text-text-secondary hover:bg-surface-hover"
                  }`}
                >
                  <LockIcon size={15} />
                  <span>Private</span>
                </button>
              </div>
            </div>
          </div>

          <div className="mt-4">
            <label
              htmlFor="new-playlist-description"
              className="block text-xs font-semibold text-text-secondary"
            >
              Description
            </label>
            <textarea
              id="new-playlist-description"
              rows={2}
              maxLength={240}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Optional summary of what this playlist covers..."
              className="mt-1.5 w-full rounded-xl border border-border-subtle bg-surface-base p-3.5 text-sm text-text-primary placeholder:text-text-muted focus:border-accent-primary focus:outline-none"
            />
          </div>

          <div className="mt-4 flex items-center justify-end gap-2">
            <button
              type="button"
              onClick={() => setIsCreateOpen(false)}
              className="rounded-full px-4 py-2 text-xs font-semibold text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
            >
              Cancel
            </button>
            <button
              type="submit"
              className="rounded-full bg-accent-primary px-5 py-2 text-xs font-semibold text-white transition-colors hover:bg-accent-primary-hover active:scale-95"
            >
              Create playlist
            </button>
          </div>
        </form>
      ) : null}

      {/* Playlists Grid or Empty State */}
      {state.playlists.length === 0 ? (
        <section
          aria-label="No playlists"
          className="flex flex-col items-center justify-center rounded-2xl border border-dashed border-border-strong bg-surface-elevated/40 px-6 py-16 text-center"
        >
          <div className="flex h-14 w-14 items-center justify-center rounded-2xl border border-border-subtle bg-surface-card text-text-secondary">
            <PlaylistsIcon size={24} />
          </div>
          <h2 className="mt-4 text-lg font-semibold text-text-primary">
            No playlists created yet
          </h2>
          <p className="mt-1.5 max-w-md text-sm text-text-secondary">
            Create your first playlist to group favorite talks, tutorials, and
            live streams together.
          </p>
          <button
            type="button"
            onClick={() => setIsCreateOpen(true)}
            className="mt-6 inline-flex items-center gap-2 rounded-full bg-accent-primary px-5 py-2 text-sm font-semibold text-white transition-colors hover:bg-accent-primary-hover active:scale-95"
          >
            <PlusIcon size={16} />
            <span>Create playlist</span>
          </button>
        </section>
      ) : (
        <div className="grid grid-cols-1 gap-6 sm:grid-cols-2 lg:grid-cols-3">
          {state.playlists.map((playlist) => {
            const firstVideoId = playlist.videoIds[0];
            const coverVideo = firstVideoId
              ? videoById.get(firstVideoId)
              : undefined;
            const validCount = playlist.videoIds.filter((id) =>
              videoById.has(id),
            ).length;

            return (
              <article
                key={playlist.id}
                className="group flex flex-col overflow-hidden rounded-2xl border border-border-subtle bg-surface-card/70 transition-colors hover:border-border-strong hover:bg-surface-card"
              >
                <Link
                  href={`/playlists/${playlist.id}`}
                  className="relative aspect-video w-full overflow-hidden bg-surface-elevated"
                >
                  {coverVideo ? (
                    <Image
                      src={coverVideo.thumbnailUrl}
                      alt={coverVideo.thumbnailAlt}
                      fill
                      unoptimized={coverVideo.thumbnailUrl.endsWith(".svg")}
                      sizes="(max-width: 640px) 100vw, (max-width: 1024px) 50vw, 33vw"
                      className="object-cover transition-transform duration-300 group-hover:scale-[1.03]"
                    />
                  ) : (
                    <div className="flex h-full w-full items-center justify-center bg-gradient-to-br from-surface-elevated to-surface-active text-text-muted">
                      <PlaylistsIcon size={36} />
                    </div>
                  )}

                  <div
                    aria-hidden="true"
                    className="pointer-events-none absolute inset-0 bg-gradient-to-t from-black/75 via-transparent to-black/25"
                  />

                  <span className="tabular-meta absolute right-3 bottom-3 inline-flex items-center gap-1.5 rounded-md bg-black/80 px-2.5 py-1 text-xs font-semibold text-white backdrop-blur-sm">
                    <PlaylistsIcon size={14} />
                    {validCount} {validCount === 1 ? "video" : "videos"}
                  </span>

                  <span className="tabular-meta absolute top-3 left-3 inline-flex items-center gap-1 rounded-full border border-white/15 bg-black/70 px-2.5 py-0.5 text-[11px] font-medium text-text-primary backdrop-blur-sm">
                    {playlist.visibility === "private" ? (
                      <>
                        <LockIcon size={11} />
                        <span>Private</span>
                      </>
                    ) : (
                      <>
                        <GlobeIcon size={11} className="text-accent-secondary" />
                        <span>Public</span>
                      </>
                    )}
                  </span>
                </Link>

                <div className="flex flex-1 flex-col justify-between gap-4 p-4">
                  <div>
                    <Link
                      href={`/playlists/${playlist.id}`}
                      className="line-clamp-1 text-base font-bold text-text-primary transition-colors hover:text-accent-secondary"
                    >
                      {playlist.title}
                    </Link>
                    <p className="mt-1 line-clamp-2 text-xs leading-relaxed text-text-secondary">
                      {playlist.description || "No description provided."}
                    </p>
                  </div>

                  <div className="flex items-center justify-between border-t border-border-subtle pt-3">
                    <Link
                      href={`/playlists/${playlist.id}`}
                      className="text-xs font-semibold text-accent-secondary transition-colors hover:text-text-primary"
                    >
                      Open playlist →
                    </Link>

                    <button
                      type="button"
                      onClick={() => deletePlaylist(playlist.id)}
                      aria-label={`Delete playlist ${playlist.title}`}
                      className="inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-xs font-medium text-text-muted transition-colors hover:bg-rose-500/10 hover:text-rose-300"
                    >
                      <TrashIcon size={13} />
                      <span>Delete</span>
                    </button>
                  </div>
                </div>
              </article>
            );
          })}
        </div>
      )}
    </div>
  );
}
