import Image from "next/image";
import { CheckIcon, VerifiedIcon } from "@/components/icons/Icons";
import type { Channel } from "@/types/video";

export interface ChannelCardProps {
  channel: Channel;
  isSubscribed: boolean;
  onToggleSubscribe: (channelId: string) => void;
  videoCount?: number;
}

export function ChannelCard({
  channel,
  isSubscribed,
  onToggleSubscribe,
  videoCount,
}: ChannelCardProps) {
  return (
    <article className="flex items-center justify-between gap-4 rounded-2xl border border-border-subtle bg-surface-card/75 p-4 transition-colors hover:border-border-strong hover:bg-surface-card">
      <div className="flex min-w-0 items-center gap-3.5">
        {channel.avatarUrl ? (
          <div className="relative h-12 w-12 shrink-0 overflow-hidden rounded-full border border-border-subtle bg-surface-elevated">
            <Image
              src={channel.avatarUrl}
              alt={channel.name}
              fill
              sizes="48px"
              className="object-cover"
            />
          </div>
        ) : (
          <div
            aria-hidden="true"
            className={`flex h-12 w-12 shrink-0 items-center justify-center rounded-full bg-gradient-to-br ${channel.avatarGradient} text-sm font-bold text-white shadow-sm`}
          >
            {channel.avatarInitials}
          </div>
        )}

        <div className="min-w-0">
          <div className="flex items-center gap-1.5">
            <h3 className="truncate text-sm font-semibold text-text-primary sm:text-base">
              {channel.name}
            </h3>
            {channel.verified ? (
              <VerifiedIcon
                size={14}
                className="text-accent-secondary"
                title="Verified channel"
              />
            ) : null}
          </div>
          <p className="tabular-meta truncate text-xs text-text-secondary">
            {channel.handle}
          </p>
          <p className="tabular-meta mt-0.5 text-[11px] text-text-muted">
            {channel.subscribersLabel}
            {typeof videoCount === "number"
              ? ` • ${videoCount} ${videoCount === 1 ? "video" : "videos"}`
              : ""}
          </p>
        </div>
      </div>

      <button
        type="button"
        aria-pressed={isSubscribed}
        onClick={() => onToggleSubscribe(channel.id)}
        className={`inline-flex h-9 shrink-0 items-center gap-1.5 rounded-full px-4 text-xs font-semibold transition-all active:scale-95 ${
          isSubscribed
            ? "border border-border-strong bg-surface-elevated text-text-primary hover:bg-surface-hover"
            : "bg-text-primary text-surface-base hover:bg-white"
        }`}
      >
        {isSubscribed ? (
          <>
            <CheckIcon size={14} className="text-accent-secondary" />
            <span>Subscribed</span>
          </>
        ) : (
          <span>Subscribe</span>
        )}
      </button>
    </article>
  );
}
