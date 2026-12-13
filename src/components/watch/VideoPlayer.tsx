"use client";

import Image from "next/image";
import { useEffect, useRef, useState } from "react";
import {
  FullscreenIcon,
  PauseIcon,
  PlayIcon,
  VolumeIcon,
  VolumeMuteIcon,
} from "@/components/icons/Icons";
import type { Video } from "@/types/video";

export interface VideoPlayerProps {
  video: Video;
}

const PLAYBACK_RATES = [1, 1.25, 1.5, 2] as const;

function parseDurationToSeconds(duration: string): number {
  if (duration === "LIVE") {
    return 0;
  }

  const parts = duration.split(":").map(Number);
  if (parts.some(Number.isNaN)) {
    return 180;
  }
  if (parts.length === 2) {
    const [minutes = 0, seconds = 0] = parts;
    return minutes * 60 + seconds;
  }
  if (parts.length === 3) {
    const [hours = 0, minutes = 0, seconds = 0] = parts;
    return hours * 3600 + minutes * 60 + seconds;
  }
  return 180;
}

function formatSeconds(totalSeconds: number): string {
  const clamped = Math.max(0, Math.floor(totalSeconds));
  const hours = Math.floor(clamped / 3600);
  const minutes = Math.floor((clamped % 3600) / 60);
  const seconds = clamped % 60;

  if (hours > 0) {
    return `${hours}:${String(minutes).padStart(2, "0")}:${String(seconds).padStart(2, "0")}`;
  }
  return `${String(minutes).padStart(2, "0")}:${String(seconds).padStart(2, "0")}`;
}

export function VideoPlayer({ video }: VideoPlayerProps) {
  const containerRef = useRef<HTMLDivElement>(null);
  const totalSeconds = parseDurationToSeconds(video.duration);
  const isSvgThumbnail = video.thumbnailUrl.endsWith(".svg");

  const [isPlaying, setIsPlaying] = useState(false);
  const [isMuted, setIsMuted] = useState(false);
  const [playbackRateIndex, setPlaybackRateIndex] = useState(0);
  const [elapsedSeconds, setElapsedSeconds] = useState(0);

  const playbackRate = PLAYBACK_RATES[playbackRateIndex] ?? 1;

  useEffect(() => {
    if (!isPlaying || video.isLive || totalSeconds <= 0) {
      return;
    }

    const intervalMs = Math.max(250, Math.round(1000 / playbackRate));
    const timer = window.setInterval(() => {
      setElapsedSeconds((prev) => {
        if (prev + 1 >= totalSeconds) {
          setIsPlaying(false);
          return totalSeconds;
        }
        return prev + 1;
      });
    }, intervalMs);

    return () => {
      window.clearInterval(timer);
    };
  }, [isPlaying, playbackRate, totalSeconds, video.isLive]);

  function handleTogglePlay() {
    if (!video.isLive && elapsedSeconds >= totalSeconds) {
      setElapsedSeconds(0);
    }
    setIsPlaying((prev) => !prev);
  }

  function handleCycleSpeed() {
    setPlaybackRateIndex((prev) => (prev + 1) % PLAYBACK_RATES.length);
  }

  function handleToggleFullscreen() {
    const element = containerRef.current;
    if (!element) {
      return;
    }

    if (document.fullscreenElement) {
      void document.exitFullscreen().catch(() => {});
    } else if (element.requestFullscreen) {
      void element.requestFullscreen().catch(() => {});
    }
  }

  const progressPercent =
    totalSeconds > 0
      ? Math.min(100, Math.round((elapsedSeconds / totalSeconds) * 100))
      : 100;

  return (
    <div
      ref={containerRef}
      className="group relative aspect-video w-full overflow-hidden rounded-2xl border border-border-subtle bg-black shadow-2xl shadow-black/60"
    >
      {/* Visual Poster / Stage Backdrop */}
      <Image
        src={video.thumbnailUrl}
        alt={video.thumbnailAlt}
        fill
        priority
        unoptimized={isSvgThumbnail}
        sizes="(max-width: 1024px) 100vw, 70vw"
        className={`object-cover transition-all duration-500 ${
          isPlaying ? "scale-[1.02] brightness-95" : "brightness-75"
        }`}
      />

      {/* Ambient Vignette */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 bg-gradient-to-t from-black/85 via-black/15 to-black/35"
      />

      {/* Top Overlay Badges */}
      <div className="pointer-events-none absolute inset-x-4 top-4 flex items-center justify-between gap-2">
        <span className="tabular-meta rounded-full border border-white/15 bg-black/60 px-3 py-1 text-[11px] font-medium text-text-secondary backdrop-blur-md">
          {video.category} • Preview Player
        </span>

        {video.isLive ? (
          <span className="tabular-meta inline-flex items-center gap-1.5 rounded-full bg-accent-live px-3 py-1 text-xs font-semibold text-white shadow-md">
            <span
              aria-hidden="true"
              className="h-2 w-2 rounded-full bg-white animate-pulse"
            />
            LIVE
          </span>
        ) : null}
      </div>

      {/* Center Play / Pause Button */}
      <button
        type="button"
        onClick={handleTogglePlay}
        aria-label={isPlaying ? "Pause preview" : "Play preview"}
        className={`absolute top-1/2 left-1/2 flex h-16 w-16 -translate-x-1/2 -translate-y-1/2 items-center justify-center rounded-full border border-white/25 bg-black/65 text-white backdrop-blur-md transition-all duration-200 hover:scale-105 hover:bg-accent-primary/90 active:scale-95 sm:h-20 sm:w-20 ${
          isPlaying ? "opacity-0 group-hover:opacity-100 focus-visible:opacity-100" : "opacity-100"
        }`}
      >
        {isPlaying ? (
          <PauseIcon size={28} />
        ) : (
          <PlayIcon size={30} className="translate-x-0.5" />
        )}
      </button>

      {/* Bottom Controls Bar */}
      <div className="absolute inset-x-0 bottom-0 flex flex-col gap-2 px-3 pt-6 pb-3 sm:px-4">
        {!video.isLive ? (
          <div className="flex items-center gap-2">
            <label htmlFor={`seek-${video.id}`} className="sr-only">
              Seek timeline
            </label>
            <input
              id={`seek-${video.id}`}
              type="range"
              min={0}
              max={totalSeconds}
              value={elapsedSeconds}
              onChange={(e) => setElapsedSeconds(Number(e.target.value))}
              style={{
                background: `linear-gradient(to right, var(--accent-primary) ${progressPercent}%, rgba(255,255,255,0.22) ${progressPercent}%)`,
              }}
              className="h-1.5 w-full cursor-pointer appearance-none rounded-full accent-accent-secondary"
            />
          </div>
        ) : (
          <div className="h-1 w-full rounded-full bg-accent-live/85" />
        )}

        <div className="flex items-center justify-between gap-2 text-white">
          <div className="flex items-center gap-1 sm:gap-2">
            <button
              type="button"
              onClick={handleTogglePlay}
              aria-label={isPlaying ? "Pause" : "Play"}
              className="inline-flex h-9 w-9 items-center justify-center rounded-full transition-colors hover:bg-white/15"
            >
              {isPlaying ? <PauseIcon size={18} /> : <PlayIcon size={18} />}
            </button>

            <button
              type="button"
              onClick={() => setIsMuted((prev) => !prev)}
              aria-label={isMuted ? "Unmute" : "Mute"}
              className="inline-flex h-9 w-9 items-center justify-center rounded-full transition-colors hover:bg-white/15"
            >
              {isMuted ? <VolumeMuteIcon size={18} /> : <VolumeIcon size={18} />}
            </button>

            <span className="tabular-meta px-1.5 text-xs text-white/90">
              {video.isLive
                ? "Live Broadcast"
                : `${formatSeconds(elapsedSeconds)} / ${video.duration}`}
            </span>
          </div>

          <div className="flex items-center gap-1 sm:gap-2">
            {!video.isLive ? (
              <button
                type="button"
                onClick={handleCycleSpeed}
                aria-label={`Playback speed ${playbackRate}x`}
                className="tabular-meta rounded-md px-2 py-1 text-xs font-semibold text-white/90 transition-colors hover:bg-white/15"
              >
                {playbackRate}x
              </button>
            ) : null}

            <button
              type="button"
              onClick={handleToggleFullscreen}
              aria-label="Toggle fullscreen"
              className="inline-flex h-9 w-9 items-center justify-center rounded-full transition-colors hover:bg-white/15"
            >
              <FullscreenIcon size={18} />
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
