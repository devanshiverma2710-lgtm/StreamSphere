"use client";

import Image from "next/image";
import Link from "next/link";
import {
  useEffect,
  useId,
  useRef,
  useState,
  type FormEvent,
  type KeyboardEvent,
  type RefObject,
} from "react";
import { CloseIcon, SearchIcon } from "@/components/icons/Icons";
import type { Video } from "@/types/video";

export interface NavbarSearchBoxProps {
  query: string;
  suggestions: readonly Video[];
  onQueryChange: (value: string) => void;
  onSubmitSearch: (value: string) => void;
  onClearSearch: () => void;
  onSelectSuggestion: (video: Video) => void;
  inputRef?: RefObject<HTMLInputElement | null>;
  placeholder?: string;
  showSubmitLabel?: boolean;
  autoFocus?: boolean;
}

export function NavbarSearchBox({
  query,
  suggestions,
  onQueryChange,
  onSubmitSearch,
  onClearSearch,
  onSelectSuggestion,
  inputRef,
  placeholder = "Search videos, channels, or topics...",
  showSubmitLabel = true,
  autoFocus = false,
}: NavbarSearchBoxProps) {
  const inputId = useId();
  const listboxId = useId();
  const containerRef = useRef<HTMLDivElement>(null);
  const internalInputRef = useRef<HTMLInputElement>(null);
  const resolvedInputRef = inputRef ?? internalInputRef;

  const [isOpen, setIsOpen] = useState(false);
  const [highlightedIndex, setHighlightedIndex] = useState(-1);

  const trimmedQuery = query.trim();
  const hasQuery = trimmedQuery.length > 0;
  const showDropdown = isOpen && hasQuery;

  useEffect(() => {
    if (autoFocus) {
      resolvedInputRef.current?.focus();
    }
  }, [autoFocus, resolvedInputRef]);

  useEffect(() => {
    if (!showDropdown) {
      return;
    }

    function handlePointerDown(event: MouseEvent) {
      if (
        containerRef.current &&
        !containerRef.current.contains(event.target as Node)
      ) {
        setIsOpen(false);
        setHighlightedIndex(-1);
      }
    }

    document.addEventListener("mousedown", handlePointerDown);
    return () => {
      document.removeEventListener("mousedown", handlePointerDown);
    };
  }, [showDropdown]);

  function closeSuggestions() {
    setIsOpen(false);
    setHighlightedIndex(-1);
  }

  function handleFormSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    closeSuggestions();
    onSubmitSearch(query);
  }

  function handleClear() {
    onClearSearch();
    setHighlightedIndex(-1);
    setIsOpen(false);
    resolvedInputRef.current?.focus();
  }

  function handleKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === "Escape") {
      if (showDropdown) {
        event.preventDefault();
        event.stopPropagation();
        closeSuggestions();
      }
      return;
    }

    if (!hasQuery || suggestions.length === 0) {
      return;
    }

    if (event.key === "ArrowDown") {
      event.preventDefault();
      if (!isOpen) {
        setIsOpen(true);
        setHighlightedIndex(0);
      } else {
        setHighlightedIndex((prev) =>
          prev + 1 >= suggestions.length ? 0 : prev + 1,
        );
      }
      return;
    }

    if (event.key === "ArrowUp") {
      event.preventDefault();
      if (!isOpen) {
        setIsOpen(true);
        setHighlightedIndex(suggestions.length - 1);
      } else {
        setHighlightedIndex((prev) =>
          prev <= 0 ? suggestions.length - 1 : prev - 1,
        );
      }
      return;
    }

    if (event.key === "Enter" && showDropdown && highlightedIndex >= 0) {
      const selectedVideo = suggestions[highlightedIndex];
      if (selectedVideo) {
        event.preventDefault();
        closeSuggestions();
        onSelectSuggestion(selectedVideo);
      }
    }
  }

  const activeSuggestion =
    highlightedIndex >= 0 ? suggestions[highlightedIndex] : undefined;
  const activeOptionId =
    showDropdown && activeSuggestion
      ? `${listboxId}-option-${activeSuggestion.id}`
      : undefined;

  return (
    <div ref={containerRef} className="relative w-full">
      <form
        role="search"
        onSubmit={handleFormSubmit}
        className="flex w-full items-center overflow-hidden rounded-full border border-border-subtle bg-surface-base/85 transition-colors focus-within:border-accent-primary focus-within:bg-surface-base hover:border-border-strong"
      >
        <label htmlFor={inputId} className="sr-only">
          Search videos, channels, or topics
        </label>
        <input
          ref={resolvedInputRef}
          id={inputId}
          type="text"
          role="combobox"
          aria-autocomplete="list"
          aria-expanded={showDropdown}
          aria-controls={listboxId}
          aria-activedescendant={activeOptionId}
          inputMode="search"
          enterKeyHint="search"
          autoComplete="off"
          value={query}
          onFocus={() => {
            if (hasQuery) {
              setIsOpen(true);
            }
          }}
          onChange={(e) => {
            const nextValue = e.target.value;
            onQueryChange(nextValue);
            setHighlightedIndex(-1);
            setIsOpen(nextValue.trim().length > 0);
          }}
          onKeyDown={handleKeyDown}
          placeholder={placeholder}
          className="h-10 w-full bg-transparent pl-4 pr-2 text-sm text-text-primary placeholder:text-text-muted focus:outline-none"
        />

        {query.length > 0 ? (
          <button
            type="button"
            onClick={handleClear}
            aria-label="Clear search"
            className="mr-1 inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
          >
            <CloseIcon size={15} />
          </button>
        ) : null}

        <button
          type="submit"
          aria-label="Search"
          className="inline-flex h-10 shrink-0 items-center justify-center gap-2 border-l border-border-subtle bg-surface-card/90 px-4 text-sm font-medium text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
        >
          <SearchIcon size={18} />
          {showSubmitLabel ? (
            <span className="hidden md:inline">Search</span>
          ) : null}
        </button>
      </form>

      {/* Suggestions Dropdown */}
      {showDropdown ? (
        <div
          id={listboxId}
          role="listbox"
          aria-label="Search suggestions"
          className="absolute top-full right-0 left-0 z-50 mt-2 overflow-hidden rounded-2xl border border-border-strong bg-surface-card/95 shadow-2xl shadow-black/80 backdrop-blur-xl"
        >
          {suggestions.length > 0 ? (
            <ul className="divide-y divide-border-subtle/60 py-1">
              {suggestions.map((video, index) => {
                const isHighlighted = index === highlightedIndex;
                const optionId = `${listboxId}-option-${video.id}`;
                const isSvgThumbnail = video.thumbnailUrl.endsWith(".svg");

                return (
                  <li
                    key={video.id}
                    id={optionId}
                    role="option"
                    aria-selected={isHighlighted}
                  >
                    <Link
                      href={`/watch/${video.id}`}
                      onClick={() => {
                        closeSuggestions();
                        onSelectSuggestion(video);
                      }}
                      onMouseEnter={() => setHighlightedIndex(index)}
                      className={`flex items-center gap-3 px-3.5 py-2.5 transition-colors ${
                        isHighlighted
                          ? "bg-surface-hover text-text-primary"
                          : "hover:bg-surface-hover/70"
                      }`}
                    >
                      <div className="relative aspect-video w-14 shrink-0 overflow-hidden rounded-md border border-border-subtle bg-surface-elevated">
                        <Image
                          src={video.thumbnailUrl}
                          alt=""
                          fill
                          unoptimized={isSvgThumbnail}
                          sizes="56px"
                          className="object-cover"
                        />
                      </div>

                      <div className="min-w-0 flex-1">
                        <p className="line-clamp-1 text-sm font-medium text-text-primary">
                          {video.title}
                        </p>
                        <p className="mt-0.5 flex items-center gap-1.5 text-xs text-text-secondary">
                          <span className="truncate">{video.channel.name}</span>
                          <span aria-hidden="true" className="text-text-muted">
                            •
                          </span>
                          <span className="tabular-meta text-text-muted">
                            {video.category}
                          </span>
                        </p>
                      </div>
                    </Link>
                  </li>
                );
              })}
            </ul>
          ) : (
            <div className="px-4 py-3 text-xs text-text-secondary">
              No instant matches for &ldquo;{trimmedQuery}&rdquo;.
            </div>
          )}

          <button
            type="button"
            onClick={() => {
              closeSuggestions();
              onSubmitSearch(query);
            }}
            className="flex w-full items-center gap-2 border-t border-border-subtle bg-surface-elevated/80 px-4 py-2.5 text-left text-xs font-medium text-accent-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
          >
            <SearchIcon size={14} />
            <span className="truncate">
              Search all results for &ldquo;{trimmedQuery}&rdquo;
            </span>
          </button>
        </div>
      ) : null}
    </div>
  );
}
