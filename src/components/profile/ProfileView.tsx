"use client";

import Link from "next/link";
import { useEffect, useState, type FormEvent } from "react";
import { CheckIcon, EditIcon } from "@/components/icons/Icons";
import { useUserLibrary } from "@/components/providers/UserLibraryProvider";

export function ProfileView() {
  const { state, updateProfile } = useUserLibrary();
  const { profile, subscribedChannelIds, playlists, likedVideoIds, watchHistory } =
    state;

  const [isEditing, setIsEditing] = useState(false);
  const [displayName, setDisplayName] = useState(profile.displayName);
  const [username, setUsername] = useState(profile.username);
  const [bio, setBio] = useState(profile.bio);
  const [savedBanner, setSavedBanner] = useState(false);

  useEffect(() => {
    if (!savedBanner) {
      return;
    }
    const timer = window.setTimeout(() => setSavedBanner(false), 2400);
    return () => window.clearTimeout(timer);
  }, [savedBanner]);

  function handleOpenEdit() {
    setDisplayName(profile.displayName);
    setUsername(profile.username);
    setBio(profile.bio);
    setIsEditing(true);
  }

  function handleSave(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!displayName.trim()) {
      return;
    }
    updateProfile({ displayName, username, bio });
    setIsEditing(false);
    setSavedBanner(true);
  }

  return (
    <div className="mx-auto flex max-w-5xl flex-col gap-8">
      {/* Profile Hero Card */}
      <section
        aria-label="User profile overview"
        className="relative overflow-hidden rounded-3xl border border-border-subtle bg-surface-elevated/80 p-6 sm:p-8"
      >
        <div
          aria-hidden="true"
          className="pointer-events-none absolute -top-24 -right-24 h-64 w-64 rounded-full bg-accent-primary/15 blur-3xl"
        />

        <div className="relative flex flex-col justify-between gap-6 sm:flex-row sm:items-start">
          <div className="flex flex-col gap-5 sm:flex-row sm:items-center">
            <div
              aria-hidden="true"
              className={`flex h-20 w-20 shrink-0 items-center justify-center rounded-full bg-gradient-to-br ${profile.avatarGradient} text-2xl font-bold tracking-wide text-white ring-4 ring-surface-card sm:h-24 sm:w-24 sm:text-3xl`}
            >
              {profile.avatarInitials}
            </div>

            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-2.5">
                <h1 className="text-2xl font-bold tracking-tight text-text-primary sm:text-3xl">
                  {profile.displayName}
                </h1>
                <span className="tabular-meta rounded-full border border-border-subtle bg-surface-card px-2.5 py-0.5 text-xs text-accent-secondary">
                  {profile.username}
                </span>
              </div>

              <p className="mt-2 max-w-2xl text-sm leading-relaxed text-text-secondary">
                {profile.bio || "No bio added yet."}
              </p>

              <div className="mt-4 flex flex-wrap items-center gap-4 text-xs text-text-muted">
                <span>
                  <strong className="tabular-meta font-semibold text-text-primary">
                    {subscribedChannelIds.length}
                  </strong>{" "}
                  {subscribedChannelIds.length === 1
                    ? "subscribed channel"
                    : "subscribed channels"}
                </span>
                <span aria-hidden="true">•</span>
                <span>
                  <strong className="tabular-meta font-semibold text-text-primary">
                    {playlists.length}
                  </strong>{" "}
                  {playlists.length === 1 ? "playlist" : "playlists"}
                </span>
              </div>
            </div>
          </div>

          <div className="flex items-center gap-2 self-start">
            {!isEditing ? (
              <button
                type="button"
                onClick={handleOpenEdit}
                className="inline-flex h-10 items-center gap-2 rounded-full border border-border-strong bg-surface-card px-4 text-sm font-semibold text-text-primary transition-colors hover:bg-surface-hover active:scale-95"
              >
                <EditIcon size={16} className="text-accent-secondary" />
                <span>Edit profile</span>
              </button>
            ) : null}
          </div>
        </div>

        {savedBanner ? (
          <div
            role="status"
            className="mt-5 inline-flex items-center gap-2 rounded-full border border-accent-secondary/30 bg-surface-card px-3.5 py-1.5 text-xs font-medium text-accent-secondary"
          >
            <CheckIcon size={14} />
            <span>Profile updated and saved locally</span>
          </div>
        ) : null}

        {/* Edit Profile Form */}
        {isEditing ? (
          <form
            onSubmit={handleSave}
            className="mt-6 border-t border-border-subtle pt-6"
          >
            <h2 className="text-base font-semibold text-text-primary">
              Edit Profile Details
            </h2>
            <div className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div>
                <label
                  htmlFor="profile-display-name"
                  className="block text-xs font-semibold text-text-secondary"
                >
                  Display name
                </label>
                <input
                  id="profile-display-name"
                  type="text"
                  required
                  maxLength={50}
                  value={displayName}
                  onChange={(e) => setDisplayName(e.target.value)}
                  className="mt-1.5 h-10 w-full rounded-xl border border-border-subtle bg-surface-base px-3.5 text-sm text-text-primary focus:border-accent-primary focus:outline-none"
                />
              </div>

              <div>
                <label
                  htmlFor="profile-username"
                  className="block text-xs font-semibold text-text-secondary"
                >
                  Username
                </label>
                <input
                  id="profile-username"
                  type="text"
                  required
                  maxLength={32}
                  value={username}
                  onChange={(e) => setUsername(e.target.value)}
                  className="tabular-meta mt-1.5 h-10 w-full rounded-xl border border-border-subtle bg-surface-base px-3.5 text-sm text-text-primary focus:border-accent-primary focus:outline-none"
                />
              </div>
            </div>

            <div className="mt-4">
              <label
                htmlFor="profile-bio"
                className="block text-xs font-semibold text-text-secondary"
              >
                Bio
              </label>
              <textarea
                id="profile-bio"
                rows={3}
                maxLength={220}
                value={bio}
                onChange={(e) => setBio(e.target.value)}
                placeholder="Tell viewers what you're exploring on StreamSphere..."
                className="mt-1.5 w-full rounded-xl border border-border-subtle bg-surface-base p-3.5 text-sm text-text-primary placeholder:text-text-muted focus:border-accent-primary focus:outline-none"
              />
            </div>

            <div className="mt-4 flex flex-wrap items-center justify-end gap-2.5">
              <button
                type="button"
                onClick={() => setIsEditing(false)}
                className="rounded-full px-4 py-2 text-sm font-medium text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
              >
                Cancel
              </button>
              <button
                type="submit"
                className="rounded-full bg-accent-primary px-5 py-2 text-sm font-semibold text-white transition-colors hover:bg-accent-primary-hover active:scale-95"
              >
                Save changes
              </button>
            </div>
          </form>
        ) : null}
      </section>

      {/* Personalization Summary Cards */}
      <section aria-label="Library summary">
        <h2 className="text-base font-bold tracking-tight text-text-primary">
          Your StreamSphere Library
        </h2>
        <div className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <Link
            href="/subscriptions"
            className="group rounded-2xl border border-border-subtle bg-surface-card/70 p-5 transition-colors hover:border-border-strong hover:bg-surface-card"
          >
            <p className="text-xs font-semibold tracking-wider text-text-muted uppercase">
              Subscriptions
            </p>
            <p className="tabular-meta mt-2 text-3xl font-bold text-text-primary">
              {subscribedChannelIds.length}
            </p>
            <p className="mt-1 text-xs text-accent-secondary group-hover:underline">
              Manage channels →
            </p>
          </Link>

          <Link
            href="/playlists"
            className="group rounded-2xl border border-border-subtle bg-surface-card/70 p-5 transition-colors hover:border-border-strong hover:bg-surface-card"
          >
            <p className="text-xs font-semibold tracking-wider text-text-muted uppercase">
              Playlists
            </p>
            <p className="tabular-meta mt-2 text-3xl font-bold text-text-primary">
              {playlists.length}
            </p>
            <p className="mt-1 text-xs text-accent-secondary group-hover:underline">
              View collections →
            </p>
          </Link>

          <Link
            href="/liked"
            className="group rounded-2xl border border-border-subtle bg-surface-card/70 p-5 transition-colors hover:border-border-strong hover:bg-surface-card"
          >
            <p className="text-xs font-semibold tracking-wider text-text-muted uppercase">
              Liked Videos
            </p>
            <p className="tabular-meta mt-2 text-3xl font-bold text-text-primary">
              {likedVideoIds.length}
            </p>
            <p className="mt-1 text-xs text-accent-secondary group-hover:underline">
              Open liked →
            </p>
          </Link>

          <Link
            href="/history"
            className="group rounded-2xl border border-border-subtle bg-surface-card/70 p-5 transition-colors hover:border-border-strong hover:bg-surface-card"
          >
            <p className="text-xs font-semibold tracking-wider text-text-muted uppercase">
              Watch History
            </p>
            <p className="tabular-meta mt-2 text-3xl font-bold text-text-primary">
              {watchHistory.length}
            </p>
            <p className="mt-1 text-xs text-accent-secondary group-hover:underline">
              Review history →
            </p>
          </Link>
        </div>
      </section>
    </div>
  );
}
