"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import {
  ArrowLeftIcon,
  BellIcon,
  CreateVideoIcon,
  MenuIcon,
  SearchIcon,
  StreamSphereLogoMark,
} from "@/components/icons/Icons";
import { NavbarSearchBox } from "@/components/layout/NavbarSearchBox";
import type { UserProfile } from "@/types/user";
import type { Video } from "@/types/video";

type ActiveMenu = "create" | "notifications" | "profile" | null;

export interface TopNavbarProps {
  searchQuery: string;
  suggestions: readonly Video[];
  onSearchChange: (value: string) => void;
  onSearchSubmit: (value: string) => void;
  onClearSearch: () => void;
  onSelectSuggestion: (video: Video) => void;
  onToggleSidebar: () => void;
  isSidebarExpanded: boolean;
  sidebarId: string;
  onLogoClick?: () => void;
  userProfile?: UserProfile;
}

const MOCK_NOTIFICATIONS = [
  {
    id: "n1",
    title: "ByteCraft uploaded a new video",
    detail: "Designing Sub-50ms Edge APIs in TypeScript",
    time: "24m ago",
    unread: true,
  },
  {
    id: "n2",
    title: "Lumina Studio is live now",
    detail: "Dark UI Motion Systems — Live Critique",
    time: "1h ago",
    unread: true,
  },
  {
    id: "n3",
    title: "Orbit Science posted",
    detail: "How James Webb Captures Deep Infrared Fields",
    time: "5h ago",
    unread: false,
  },
] as const;

export function TopNavbar({
  searchQuery,
  suggestions,
  onSearchChange,
  onSearchSubmit,
  onClearSearch,
  onSelectSuggestion,
  onToggleSidebar,
  isSidebarExpanded,
  sidebarId,
  onLogoClick,
  userProfile,
}: TopNavbarProps) {
  const actionsContainerRef = useRef<HTMLDivElement>(null);

  const [isMobileSearchOpen, setIsMobileSearchOpen] = useState(false);
  const [activeMenu, setActiveMenu] = useState<ActiveMenu>(null);
  const [hasUnreadNotifications, setHasUnreadNotifications] = useState(true);

  useEffect(() => {
    if (!activeMenu && !isMobileSearchOpen) {
      return;
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setActiveMenu(null);
        setIsMobileSearchOpen(false);
      }
    }

    function handlePointerDown(event: MouseEvent) {
      if (
        activeMenu &&
        actionsContainerRef.current &&
        !actionsContainerRef.current.contains(event.target as Node)
      ) {
        setActiveMenu(null);
      }
    }

    window.addEventListener("keydown", handleKeyDown);
    document.addEventListener("mousedown", handlePointerDown);

    return () => {
      window.removeEventListener("keydown", handleKeyDown);
      document.removeEventListener("mousedown", handlePointerDown);
    };
  }, [activeMenu, isMobileSearchOpen]);

  function toggleMenu(menu: Exclude<ActiveMenu, null>) {
    setActiveMenu((prev) => (prev === menu ? null : menu));
    if (menu === "notifications") {
      setHasUnreadNotifications(false);
    }
  }

  return (
    <header className="sticky top-0 z-40 h-navbar w-full border-b border-border-subtle bg-surface-elevated/85 backdrop-blur-xl">
      <div className="flex h-full items-center justify-between gap-3 px-3 sm:px-5">
        {isMobileSearchOpen ? (
          <div className="flex w-full items-center gap-2 sm:hidden">
            <button
              type="button"
              onClick={() => setIsMobileSearchOpen(false)}
              aria-label="Exit search"
              className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
            >
              <ArrowLeftIcon size={20} />
            </button>

            <div className="flex-1">
              <NavbarSearchBox
                query={searchQuery}
                suggestions={suggestions}
                onQueryChange={onSearchChange}
                onSubmitSearch={(value) => {
                  setIsMobileSearchOpen(false);
                  onSearchSubmit(value);
                }}
                onClearSearch={onClearSearch}
                onSelectSuggestion={(video) => {
                  setIsMobileSearchOpen(false);
                  onSelectSuggestion(video);
                }}
                placeholder="Search StreamSphere..."
                showSubmitLabel={false}
                autoFocus
              />
            </div>
          </div>
        ) : (
          <>
            {/* Left: Sidebar Toggle + StreamSphere Brand */}
            <div className="flex items-center gap-2 sm:gap-3">
              <button
                type="button"
                onClick={onToggleSidebar}
                aria-label="Toggle navigation sidebar"
                aria-expanded={isSidebarExpanded}
                aria-controls={sidebarId}
                className="inline-flex h-10 w-10 items-center justify-center rounded-full text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary active:scale-95"
              >
                <MenuIcon size={20} />
              </button>

              <Link
                href="/"
                onClick={() => onLogoClick?.()}
                className="group inline-flex items-center gap-2.5 rounded-lg py-1 pr-2 transition-opacity hover:opacity-90"
              >
                <StreamSphereLogoMark size={30} />
                <span className="text-lg font-semibold tracking-tight text-text-primary">
                  Stream
                  <span className="bg-gradient-to-r from-accent-primary to-accent-secondary bg-clip-text text-transparent">
                    Sphere
                  </span>
                </span>
              </Link>
            </div>

            {/* Center: Responsive Search Bar (Tablet & Desktop) */}
            <div className="hidden max-w-xl flex-1 sm:block">
              <NavbarSearchBox
                query={searchQuery}
                suggestions={suggestions}
                onQueryChange={onSearchChange}
                onSubmitSearch={onSearchSubmit}
                onClearSearch={onClearSearch}
                onSelectSuggestion={onSelectSuggestion}
              />
            </div>

            {/* Right: Mobile Search Trigger + Create, Notifications, Profile */}
            <div
              ref={actionsContainerRef}
              className="relative flex items-center gap-1.5 sm:gap-2"
            >
              <button
                type="button"
                onClick={() => setIsMobileSearchOpen(true)}
                aria-label="Open search"
                className="inline-flex h-10 w-10 items-center justify-center rounded-full text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary sm:hidden"
              >
                <SearchIcon size={20} />
              </button>

              <button
                type="button"
                onClick={() => toggleMenu("create")}
                aria-label="Create content"
                aria-expanded={activeMenu === "create"}
                aria-haspopup="menu"
                className="inline-flex h-9 items-center gap-2 rounded-full border border-border-subtle bg-surface-card px-3 text-sm font-medium text-text-primary transition-all hover:border-border-strong hover:bg-surface-hover active:scale-95"
              >
                <CreateVideoIcon size={18} className="text-accent-secondary" />
                <span className="hidden md:inline">Create</span>
              </button>

              <button
                type="button"
                onClick={() => toggleMenu("notifications")}
                aria-label={
                  hasUnreadNotifications
                    ? "Notifications (unread updates)"
                    : "Notifications"
                }
                aria-expanded={activeMenu === "notifications"}
                aria-haspopup="dialog"
                className="relative inline-flex h-10 w-10 items-center justify-center rounded-full text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary active:scale-95"
              >
                <BellIcon size={20} />
                {hasUnreadNotifications ? (
                  <span
                    aria-hidden="true"
                    className="absolute top-2 right-2.5 h-2 w-2 rounded-full bg-accent-live ring-2 ring-surface-elevated"
                  />
                ) : null}
              </button>

              <button
                type="button"
                onClick={() => toggleMenu("profile")}
                aria-label="User profile menu"
                aria-expanded={activeMenu === "profile"}
                aria-haspopup="menu"
                className={`inline-flex h-9 w-9 items-center justify-center rounded-full bg-gradient-to-br ${
                  userProfile?.avatarGradient ?? "from-accent-primary to-accent-secondary"
                } p-[1.5px] transition-transform hover:scale-105 active:scale-95`}
              >
                <span className="flex h-full w-full items-center justify-center rounded-full bg-surface-elevated text-xs font-semibold tracking-wide text-text-primary">
                  {userProfile?.avatarInitials ?? "SS"}
                </span>
              </button>

              {/* Lightweight Action Popovers */}
              {activeMenu === "create" ? (
                <div
                  role="menu"
                  aria-label="Create options"
                  className="absolute top-12 right-0 z-50 w-52 rounded-xl border border-border-strong bg-surface-card p-1.5 shadow-2xl shadow-black/60"
                >
                  <Link
                    href="/playlists"
                    role="menuitem"
                    onClick={() => setActiveMenu(null)}
                    className="flex w-full items-center justify-between rounded-lg px-3 py-2 text-left text-sm text-text-primary transition-colors hover:bg-surface-hover"
                  >
                    <span>New playlist</span>
                    <span className="tabular-meta text-[11px] text-accent-secondary">
                      Open
                    </span>
                  </Link>
                  <button
                    type="button"
                    role="menuitem"
                    onClick={() => setActiveMenu(null)}
                    className="flex w-full items-center justify-between rounded-lg px-3 py-2 text-left text-sm text-text-secondary transition-colors hover:bg-surface-hover"
                  >
                    <span>Upload video</span>
                    <span className="tabular-meta text-[11px] text-text-muted">
                      Soon
                    </span>
                  </button>
                  <button
                    type="button"
                    role="menuitem"
                    onClick={() => setActiveMenu(null)}
                    className="flex w-full items-center justify-between rounded-lg px-3 py-2 text-left text-sm text-text-secondary transition-colors hover:bg-surface-hover"
                  >
                    <span>Start live stream</span>
                    <span className="tabular-meta text-[11px] text-text-muted">
                      Soon
                    </span>
                  </button>
                </div>
              ) : null}

              {activeMenu === "notifications" ? (
                <div
                  role="dialog"
                  aria-label="Notifications"
                  className="absolute top-12 right-0 z-50 w-80 max-w-[calc(100vw-1.5rem)] rounded-xl border border-border-strong bg-surface-card p-2 shadow-2xl shadow-black/60"
                >
                  <div className="flex items-center justify-between border-b border-border-subtle px-2.5 py-2">
                    <span className="text-sm font-semibold text-text-primary">
                      Notifications
                    </span>
                    <span className="tabular-meta text-xs text-text-muted">
                      Recent
                    </span>
                  </div>
                  <ul className="mt-1 space-y-1">
                    {MOCK_NOTIFICATIONS.map((item) => (
                      <li key={item.id}>
                        <button
                          type="button"
                          onClick={() => setActiveMenu(null)}
                          className="flex w-full flex-col gap-0.5 rounded-lg px-2.5 py-2 text-left transition-colors hover:bg-surface-hover"
                        >
                          <span className="text-xs font-medium text-text-primary">
                            {item.title}
                          </span>
                          <span className="line-clamp-1 text-xs text-text-secondary">
                            {item.detail}
                          </span>
                          <span className="tabular-meta text-[11px] text-text-muted">
                            {item.time}
                          </span>
                        </button>
                      </li>
                    ))}
                  </ul>
                </div>
              ) : null}

              {activeMenu === "profile" ? (
                <div
                  role="menu"
                  aria-label="Account menu"
                  className="absolute top-12 right-0 z-50 w-56 rounded-xl border border-border-strong bg-surface-card p-2 shadow-2xl shadow-black/60"
                >
                  <div className="border-b border-border-subtle px-2.5 py-2">
                    <p className="truncate text-sm font-semibold text-text-primary">
                      {userProfile?.displayName ?? "StreamSphere User"}
                    </p>
                    <p className="tabular-meta truncate text-xs text-text-muted">
                      {userProfile?.username ?? "@streamsphere"}
                    </p>
                  </div>
                  <div className="mt-1 space-y-0.5">
                    <Link
                      href="/profile"
                      role="menuitem"
                      onClick={() => setActiveMenu(null)}
                      className="block w-full rounded-lg px-2.5 py-2 text-left text-sm text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
                    >
                      Your profile
                    </Link>
                    <Link
                      href="/subscriptions"
                      role="menuitem"
                      onClick={() => setActiveMenu(null)}
                      className="block w-full rounded-lg px-2.5 py-2 text-left text-sm text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
                    >
                      Subscriptions
                    </Link>
                    <Link
                      href="/playlists"
                      role="menuitem"
                      onClick={() => setActiveMenu(null)}
                      className="block w-full rounded-lg px-2.5 py-2 text-left text-sm text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
                    >
                      Playlists
                    </Link>
                    <Link
                      href="/liked"
                      role="menuitem"
                      onClick={() => setActiveMenu(null)}
                      className="block w-full rounded-lg px-2.5 py-2 text-left text-sm text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
                    >
                      Liked videos
                    </Link>
                  </div>
                </div>
              ) : null}
            </div>
          </>
        )}
      </div>
    </header>
  );
}
