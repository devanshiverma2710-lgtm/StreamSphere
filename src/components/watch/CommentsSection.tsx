"use client";

import { useState, type FormEvent } from "react";
import { LikedVideosIcon } from "@/components/icons/Icons";
import type { VideoComment } from "@/types/video";

export interface CommentsSectionProps {
  videoId: string;
  initialComments: readonly VideoComment[];
}

export function CommentsSection({
  videoId,
  initialComments,
}: CommentsSectionProps) {
  const [comments, setComments] = useState<readonly VideoComment[]>(
    initialComments,
  );
  const [draftComment, setDraftComment] = useState("");
  const [isComposerFocused, setIsComposerFocused] = useState(false);
  const [likedCommentIds, setLikedCommentIds] = useState<ReadonlySet<string>>(
    () => new Set(),
  );

  function handleAddComment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = draftComment.trim();
    if (!trimmed) {
      return;
    }

    const newComment: VideoComment = {
      id: `${videoId}-local-${Date.now()}`,
      videoId,
      authorName: "You",
      authorHandle: "@streamsphere.dev",
      authorInitials: "SS",
      authorGradient: "from-accent-primary to-accent-secondary",
      content: trimmed,
      publishedLabel: "Just now",
      likesCount: 0,
    };

    const pinned = comments.filter((comment) => comment.isPinned);
    const regular = comments.filter((comment) => !comment.isPinned);

    setComments([...pinned, newComment, ...regular]);
    setDraftComment("");
    setIsComposerFocused(false);
  }

  function handleToggleCommentLike(commentId: string) {
    setLikedCommentIds((prev) => {
      const next = new Set(prev);
      if (next.has(commentId)) {
        next.delete(commentId);
      } else {
        next.add(commentId);
      }
      return next;
    });
  }

  return (
    <section aria-label="Comments" className="mt-6 border-t border-border-subtle pt-6">
      <div className="flex items-center gap-3">
        <h2 className="text-lg font-bold tracking-tight text-text-primary">
          Comments
        </h2>
        <span className="tabular-meta rounded-full border border-border-subtle bg-surface-elevated px-2.5 py-0.5 text-xs text-text-secondary">
          {comments.length}
        </span>
      </div>

      {/* Add a comment form (frontend-only state) */}
      <form onSubmit={handleAddComment} className="mt-4 flex items-start gap-3">
        <div
          aria-hidden="true"
          className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-accent-primary to-accent-secondary text-xs font-bold text-white"
        >
          SS
        </div>

        <div className="flex-1">
          <label htmlFor={`comment-input-${videoId}`} className="sr-only">
            Add a comment
          </label>
          <input
            id={`comment-input-${videoId}`}
            type="text"
            value={draftComment}
            onFocus={() => setIsComposerFocused(true)}
            onChange={(e) => setDraftComment(e.target.value)}
            placeholder="Add a comment..."
            className="w-full border-b border-border-subtle bg-transparent pb-2 text-sm text-text-primary placeholder:text-text-muted transition-colors focus:border-accent-primary focus:outline-none"
          />

          {isComposerFocused || draftComment.length > 0 ? (
            <div className="mt-2.5 flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={() => {
                  setDraftComment("");
                  setIsComposerFocused(false);
                }}
                className="rounded-full px-3.5 py-1.5 text-xs font-semibold text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={draftComment.trim().length === 0}
                className="rounded-full bg-accent-primary px-4 py-1.5 text-xs font-semibold text-white transition-colors hover:bg-accent-primary-hover disabled:cursor-not-allowed disabled:bg-surface-card disabled:text-text-muted"
              >
                Comment
              </button>
            </div>
          ) : null}
        </div>
      </form>

      {/* Comments List */}
      <ul className="mt-6 space-y-5">
        {comments.map((comment) => {
          const isLiked = likedCommentIds.has(comment.id);
          const displayedLikes = comment.likesCount + (isLiked ? 1 : 0);

          return (
            <li key={comment.id} className="flex items-start gap-3">
              <div
                aria-hidden="true"
                className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-gradient-to-br ${comment.authorGradient} text-xs font-bold text-white`}
              >
                {comment.authorInitials}
              </div>

              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-2 text-xs">
                  <span className="font-semibold text-text-primary">
                    {comment.authorHandle}
                  </span>
                  <span className="text-text-muted">
                    {comment.publishedLabel}
                  </span>
                  {comment.isPinned ? (
                    <span className="rounded-full border border-border-subtle bg-surface-card px-2 py-0.5 text-[10px] font-semibold text-text-secondary">
                      Pinned
                    </span>
                  ) : null}
                </div>

                <p className="mt-1 text-sm leading-relaxed text-text-secondary">
                  {comment.content}
                </p>

                <div className="mt-2 flex items-center gap-2">
                  <button
                    type="button"
                    aria-pressed={isLiked}
                    aria-label={`Like comment by ${comment.authorName}`}
                    onClick={() => handleToggleCommentLike(comment.id)}
                    className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs transition-colors ${
                      isLiked
                        ? "bg-surface-active text-accent-secondary"
                        : "text-text-muted hover:bg-surface-hover hover:text-text-primary"
                    }`}
                  >
                    <LikedVideosIcon size={14} filled={isLiked} />
                    <span className="tabular-meta">{displayedLikes}</span>
                  </button>
                </div>
              </div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
