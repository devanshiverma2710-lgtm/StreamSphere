import Image from "next/image";
import Link from "next/link";
import { VerifiedIcon } from "@/components/icons/Icons";
import type { Video } from "@/types/video";

export type VideoCardVariant = "grid" | "compact";

export interface VideoCardProps {
  video: Video;
  href?: string;
  variant?: VideoCardVariant;
  onSelect?: (video: Video) => void;
  priority?: boolean;
}

export function VideoCard({
  video,
  href,
  variant = "grid",
  onSelect,
  priority = false,
}: VideoCardProps) {
  const isCompact = variant === "compact";
  const isSvgThumbnail = video.thumbnailUrl.endsWith(".svg");
  const resolvedHref = href ?? `/watch/${video.id}`;

  const cardClasses = `group flex w-full text-left transition-colors duration-200 hover:bg-surface-card/65 ${
    isCompact
      ? "items-start gap-3 rounded-xl p-1.5 -m-1.5"
      : "h-full flex-col gap-3 rounded-2xl p-2 -m-2"
  }`;

  const content = (
    <>
      {/* 16:9 Thumbnail Container */}
      <div
        className={`relative aspect-video overflow-hidden border border-border-subtle bg-surface-card ${
          isCompact ? "w-40 shrink-0 rounded-lg sm:w-44" : "w-full rounded-xl"
        }`}
      >
        <Image
          src={video.thumbnailUrl}
          alt={video.thumbnailAlt}
          fill
          priority={priority}
          unoptimized={isSvgThumbnail}
          sizes={
            isCompact
              ? "176px"
              : "(max-width: 640px) 100vw, (max-width: 1024px) 50vw, (max-width: 1280px) 33vw, 25vw"
          }
          className="object-cover transition-transform duration-300 ease-out group-hover:scale-[1.03]"
        />

        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-x-0 bottom-0 h-12 bg-gradient-to-t from-black/70 via-black/20 to-transparent"
        />

        {video.isShort && !isCompact ? (
          <span className="tabular-meta absolute top-2.5 left-2.5 rounded-md border border-white/15 bg-black/75 px-2 py-0.5 text-[10px] font-semibold tracking-wider text-accent-secondary uppercase backdrop-blur-sm">
            Short
          </span>
        ) : null}

        {video.isLive ? (
          <span
            className={`tabular-meta absolute inline-flex items-center gap-1 rounded-md bg-accent-live px-1.5 py-0.5 font-semibold tracking-wide text-white shadow-sm ${
              isCompact
                ? "right-1.5 bottom-1.5 text-[10px]"
                : "right-2.5 bottom-2.5 gap-1.5 px-2 text-[11px]"
            }`}
          >
            <span
              aria-hidden="true"
              className="h-1.5 w-1.5 rounded-full bg-white animate-pulse"
            />
            LIVE
          </span>
        ) : (
          <span
            className={`tabular-meta absolute rounded-md bg-black/80 font-medium text-white backdrop-blur-sm ${
              isCompact
                ? "right-1.5 bottom-1.5 px-1.5 py-0.5 text-[10px]"
                : "right-2.5 bottom-2.5 px-2 py-0.5 text-xs"
            }`}
          >
            {video.duration}
          </span>
        )}
      </div>

      {/* Metadata Row */}
      <div
        className={`flex min-w-0 flex-1 items-start ${
          isCompact ? "py-0.5" : "gap-3 px-0.5"
        }`}
      >
        {!isCompact ? (
          video.channel.avatarUrl ? (
            <div className="relative h-9 w-9 shrink-0 overflow-hidden rounded-full border border-border-subtle bg-surface-card">
              <Image
                src={video.channel.avatarUrl}
                alt={video.channel.name}
                fill
                sizes="36px"
                className="object-cover"
              />
            </div>
          ) : (
            <div
              aria-hidden="true"
              className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-gradient-to-br ${video.channel.avatarGradient} text-xs font-bold text-white shadow-sm`}
            >
              {video.channel.avatarInitials}
            </div>
          )
        ) : null}

        <div className="min-w-0 flex-1">
          <h3
            className={`line-clamp-2 font-semibold text-text-primary transition-colors group-hover:text-white ${
              isCompact ? "text-sm leading-snug" : "text-[15px] leading-snug"
            }`}
          >
            {video.title}
          </h3>

          <div
            className={`flex items-center gap-1.5 text-text-secondary ${
              isCompact ? "mt-1 text-[11px]" : "mt-1 text-xs"
            }`}
          >
            <span className="truncate font-medium transition-colors group-hover:text-text-primary">
              {video.channel.name}
            </span>
            {video.channel.verified ? (
              <VerifiedIcon
                size={isCompact ? 12 : 13}
                className="text-accent-secondary"
                title="Verified channel"
              />
            ) : null}
          </div>

          <p
            className={`mt-0.5 flex flex-wrap items-center gap-1.5 text-text-muted ${
              isCompact ? "text-[11px]" : "text-xs"
            }`}
          >
            <span className="tabular-meta">{video.viewsLabel}</span>
            <span aria-hidden="true">•</span>
            <span>{video.uploadedLabel}</span>
          </p>
        </div>
      </div>
    </>
  );

  return (
    <article className={isCompact ? undefined : "h-full"}>
      {onSelect ? (
        <button
          type="button"
          onClick={() => onSelect(video)}
          className={cardClasses}
        >
          {content}
        </button>
      ) : (
        <Link href={resolvedHref} className={cardClasses}>
          {content}
        </Link>
      )}
    </article>
  );
}

export function VideoCardSkeleton() {
  return (
    <div
      aria-hidden="true"
      className="flex flex-col gap-3 rounded-2xl p-2 -m-2 animate-pulse"
    >
      <div className="aspect-video w-full rounded-xl bg-surface-card" />
      <div className="flex items-start gap-3 px-0.5">
        <div className="h-9 w-9 shrink-0 rounded-full bg-surface-card" />
        <div className="flex-1 space-y-2 pt-0.5">
          <div className="h-4 w-11/12 rounded bg-surface-card" />
          <div className="h-4 w-3/4 rounded bg-surface-card" />
          <div className="h-3 w-1/2 rounded bg-surface-elevated" />
        </div>
      </div>
    </div>
  );
}
