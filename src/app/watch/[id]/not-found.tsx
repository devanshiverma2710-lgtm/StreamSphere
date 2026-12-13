import Link from "next/link";
import { ArrowLeftIcon, PlayIcon } from "@/components/icons/Icons";

export default function VideoNotFound() {
  return (
    <section
      aria-label="Video not found"
      className="mx-auto flex max-w-lg flex-col items-center justify-center rounded-2xl border border-border-subtle bg-surface-elevated/60 px-6 py-16 text-center shadow-xl shadow-black/40"
    >
      <div className="flex h-16 w-16 items-center justify-center rounded-2xl border border-border-strong bg-surface-card text-accent-secondary">
        <PlayIcon size={28} />
      </div>

      <p className="tabular-meta mt-5 text-xs font-semibold tracking-widest text-accent-secondary uppercase">
        404 • Stream Unavailable
      </p>
      <h1 className="mt-2 text-2xl font-bold tracking-tight text-text-primary">
        This video isn&apos;t available
      </h1>
      <p className="mt-2 text-sm leading-relaxed text-text-secondary">
        The video link may be outdated, removed, or the video ID doesn&apos;t
        exist in the current StreamSphere catalog.
      </p>

      <Link
        href="/"
        className="mt-7 inline-flex items-center gap-2 rounded-full bg-accent-primary px-5 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-accent-primary-hover active:scale-95"
      >
        <ArrowLeftIcon size={16} />
        <span>Back to Home</span>
      </Link>
    </section>
  );
}
