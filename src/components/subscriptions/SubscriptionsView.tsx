"use client";

import Link from "next/link";
import { useMemo } from "react";
import { ChannelCard } from "@/components/channel/ChannelCard";
import { SubscriptionsIcon } from "@/components/icons/Icons";
import { useUserLibrary } from "@/components/providers/UserLibraryProvider";
import { VideoGrid } from "@/components/video/VideoGrid";
import type { Channel, Video } from "@/types/video";

export interface SubscriptionsViewProps {
  channels: readonly Channel[];
  videos: readonly Video[];
}

export function SubscriptionsView({
  channels,
  videos,
}: SubscriptionsViewProps) {
  const { state, isSubscribed, toggleSubscription } = useUserLibrary();

  const videoCountsByChannel = useMemo(() => {
    const counts = new Map<string, number>();
    for (const video of videos) {
      counts.set(video.channel.id, (counts.get(video.channel.id) ?? 0) + 1);
    }
    return counts;
  }, [videos]);

  const subscribedChannels = useMemo(
    () => channels.filter((channel) => isSubscribed(channel.id)),
    [channels, isSubscribed],
  );

  const discoverChannels = useMemo(
    () => channels.filter((channel) => !isSubscribed(channel.id)),
    [channels, isSubscribed],
  );

  const recentVideos = useMemo(() => {
    const subscribedSet = new Set(state.subscribedChannelIds);
    return videos
      .filter((video) => subscribedSet.has(video.channel.id))
      .sort(
        (a, b) =>
          new Date(b.publishedAt).getTime() - new Date(a.publishedAt).getTime(),
      );
  }, [videos, state.subscribedChannelIds]);

  return (
    <div className="flex flex-col gap-8">
      {/* Header */}
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-border-subtle pb-5">
        <div>
          <p className="tabular-meta text-xs font-semibold tracking-wider text-accent-secondary uppercase">
            Subscriptions
          </p>
          <h1 className="mt-1 text-xl font-bold tracking-tight text-text-primary sm:text-2xl">
            Your Channels &amp; Feed
          </h1>
          <p className="mt-0.5 text-sm text-text-secondary">
            Manage channels you follow and catch their latest uploads.
          </p>
        </div>

        <span className="tabular-meta rounded-full border border-border-subtle bg-surface-elevated px-3 py-1 text-xs text-text-secondary">
          {subscribedChannels.length}{" "}
          {subscribedChannels.length === 1 ? "channel" : "channels"}
        </span>
      </div>

      {/* Subscribed Channels Section */}
      <section aria-label="Subscribed channels">
        <h2 className="text-base font-bold tracking-tight text-text-primary">
          Subscribed Channels
        </h2>

        {subscribedChannels.length === 0 ? (
          <div className="mt-4 flex flex-col items-center justify-center rounded-2xl border border-dashed border-border-strong bg-surface-elevated/40 px-6 py-12 text-center">
            <div className="flex h-12 w-12 items-center justify-center rounded-2xl border border-border-subtle bg-surface-card text-text-secondary">
              <SubscriptionsIcon size={22} />
            </div>
            <h3 className="mt-3 text-base font-semibold text-text-primary">
              No active subscriptions yet
            </h3>
            <p className="mt-1 max-w-md text-sm text-text-secondary">
              Subscribe to creators below or while watching any video to build
              your personal feed.
            </p>
          </div>
        ) : (
          <div className="mt-4 grid grid-cols-1 gap-4 md:grid-cols-2 xl:grid-cols-3">
            {subscribedChannels.map((channel) => (
              <ChannelCard
                key={channel.id}
                channel={channel}
                isSubscribed
                onToggleSubscribe={toggleSubscription}
                videoCount={videoCountsByChannel.get(channel.id)}
              />
            ))}
          </div>
        )}
      </section>

      {/* Recent Videos from Subscribed Channels */}
      {subscribedChannels.length > 0 ? (
        <section aria-label="Recent videos from subscribed channels">
          <div className="mb-4 flex items-center justify-between">
            <h2 className="text-base font-bold tracking-tight text-text-primary">
              Recent Uploads
            </h2>
            <span className="tabular-meta text-xs text-text-muted">
              {recentVideos.length}{" "}
              {recentVideos.length === 1 ? "video" : "videos"}
            </span>
          </div>

          <VideoGrid videos={recentVideos} />
        </section>
      ) : null}

      {/* Discover More Channels */}
      {discoverChannels.length > 0 ? (
        <section
          aria-label="More channels to follow"
          className="border-t border-border-subtle pt-6"
        >
          <div className="flex items-center justify-between">
            <h2 className="text-base font-bold tracking-tight text-text-primary">
              Discover Channels
            </h2>
            <Link
              href="/"
              className="text-xs font-medium text-accent-secondary transition-colors hover:text-text-primary"
            >
              Browse all videos →
            </Link>
          </div>

          <div className="mt-4 grid grid-cols-1 gap-4 md:grid-cols-2 xl:grid-cols-3">
            {discoverChannels.map((channel) => (
              <ChannelCard
                key={channel.id}
                channel={channel}
                isSubscribed={false}
                onToggleSubscribe={toggleSubscription}
                videoCount={videoCountsByChannel.get(channel.id)}
              />
            ))}
          </div>
        </section>
      ) : null}
    </div>
  );
}
