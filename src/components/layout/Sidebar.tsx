"use client";

import Link from "next/link";
import { useEffect, useRef, type ComponentType } from "react";
import {
  CloseIcon,
  HistoryIcon,
  HomeIcon,
  LikedVideosIcon,
  PlaylistsIcon,
  ShortsIcon,
  StreamSphereLogoMark,
  SubscriptionsIcon,
  UserIcon,
  type IconProps,
} from "@/components/icons/Icons";
import type { NavItemConfig, NavItemId } from "@/types/navigation";
import type { UserProfile } from "@/types/user";

export interface SidebarProps {
  id: string;
  activeItem: NavItemId;
  onSelectItem: (item: NavItemId) => void;
  isDesktopCollapsed: boolean;
  isMobileOpen: boolean;
  onCloseMobile: () => void;
  userProfile?: UserProfile;
}

interface NavDefinition extends NavItemConfig {
  icon: ComponentType<IconProps & { filled?: boolean }>;
}

const NAV_ITEMS: readonly NavDefinition[] = [
  {
    id: "home",
    label: "Home",
    shortLabel: "Home",
    href: "/",
    section: "primary",
    icon: HomeIcon,
  },
  {
    id: "shorts",
    label: "Shorts",
    shortLabel: "Shorts",
    section: "primary",
    icon: ShortsIcon,
  },
  {
    id: "subscriptions",
    label: "Subscriptions",
    shortLabel: "Subs",
    href: "/subscriptions",
    section: "primary",
    icon: SubscriptionsIcon,
  },
  {
    id: "history",
    label: "History",
    shortLabel: "History",
    href: "/history",
    section: "library",
    icon: HistoryIcon,
  },
  {
    id: "playlists",
    label: "Playlists",
    shortLabel: "Playlists",
    href: "/playlists",
    section: "library",
    icon: PlaylistsIcon,
  },
  {
    id: "liked",
    label: "Liked Videos",
    shortLabel: "Liked",
    href: "/liked",
    section: "library",
    icon: LikedVideosIcon,
  },
  {
    id: "profile",
    label: "Profile",
    shortLabel: "Profile",
    href: "/profile",
    section: "library",
    icon: UserIcon,
  },
];

const PRIMARY_ITEMS = NAV_ITEMS.filter((item) => item.section === "primary");
const LIBRARY_ITEMS = NAV_ITEMS.filter((item) => item.section === "library");

interface NavButtonProps {
  item: NavDefinition;
  isActive: boolean;
  compact: boolean;
  onClick: () => void;
}

function SidebarNavItem({
  item,
  isActive,
  compact,
  onClick,
}: NavButtonProps) {
  const Icon = item.icon;
  const classes = `group relative flex w-full items-center rounded-xl transition-colors ${
    compact
      ? "flex-col justify-center gap-1 px-1.5 py-2.5 text-center"
      : "gap-3.5 px-3 py-2.5 text-left"
  } ${
    isActive
      ? "bg-surface-active text-text-primary font-semibold"
      : "text-text-secondary hover:bg-surface-hover hover:text-text-primary font-medium"
  }`;

  const content = (
    <>
      {isActive && !compact ? (
        <span
          aria-hidden="true"
          className="absolute left-0 top-2 bottom-2 w-1 rounded-r-full bg-gradient-to-b from-accent-primary to-accent-secondary"
        />
      ) : null}

      <Icon
        size={20}
        filled={
          isActive &&
          (item.id === "home" || item.id === "liked" || item.id === "profile")
        }
        className={`transition-transform duration-150 group-hover:scale-105 ${
          isActive ? "text-accent-secondary" : "text-current"
        }`}
      />

      <span
        className={
          compact
            ? "line-clamp-1 text-[10px] leading-tight tracking-tight"
            : "truncate text-sm"
        }
      >
        {compact ? (item.shortLabel ?? item.label) : item.label}
      </span>
    </>
  );

  if (item.href) {
    return (
      <Link
        href={item.href}
        onClick={onClick}
        aria-current={isActive ? "page" : undefined}
        title={compact ? item.label : undefined}
        className={classes}
      >
        {content}
      </Link>
    );
  }

  return (
    <button
      type="button"
      onClick={onClick}
      aria-current={isActive ? "page" : undefined}
      title={compact ? item.label : undefined}
      className={classes}
    >
      {content}
    </button>
  );
}

interface SidebarContentProps {
  activeItem: NavItemId;
  compact: boolean;
  onSelect: (id: NavItemId) => void;
}

function SidebarNavigationList({
  activeItem,
  compact,
  onSelect,
}: SidebarContentProps) {
  return (
    <nav
      aria-label="Main navigation"
      className="flex flex-1 flex-col gap-4 overflow-y-auto px-2.5 py-3"
    >
      <ul className="space-y-1">
        {PRIMARY_ITEMS.map((item) => (
          <li key={item.id}>
            <SidebarNavItem
              item={item}
              isActive={activeItem === item.id}
              compact={compact}
              onClick={() => onSelect(item.id)}
            />
          </li>
        ))}
      </ul>

      <div className="border-t border-border-subtle pt-3">
        {!compact ? (
          <p className="mb-1.5 px-3 text-[11px] font-semibold tracking-wider text-text-muted uppercase">
            You
          </p>
        ) : null}
        <ul className="space-y-1">
          {LIBRARY_ITEMS.map((item) => (
            <li key={item.id}>
              <SidebarNavItem
                item={item}
                isActive={activeItem === item.id}
                compact={compact}
                onClick={() => onSelect(item.id)}
              />
            </li>
          ))}
        </ul>
      </div>
    </nav>
  );
}

export function Sidebar({
  id,
  activeItem,
  onSelectItem,
  isDesktopCollapsed,
  isMobileOpen,
  onCloseMobile,
  userProfile,
}: SidebarProps) {
  const closeButtonRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (!isMobileOpen) {
      return;
    }

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    closeButtonRef.current?.focus();

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        onCloseMobile();
      }
    }

    window.addEventListener("keydown", handleKeyDown);
    return () => {
      document.body.style.overflow = previousOverflow;
      window.removeEventListener("keydown", handleKeyDown);
    };
  }, [isMobileOpen, onCloseMobile]);

  function handleMobileSelect(item: NavItemId) {
    onSelectItem(item);
    onCloseMobile();
  }

  return (
    <>
      {/* Desktop Sticky Rail (Expanded or Collapsed) */}
      <aside
        id={id}
        aria-label="Sidebar navigation"
        className={`hidden lg:sticky lg:top-navbar lg:flex lg:h-[calc(100dvh-var(--navbar-height))] lg:shrink-0 lg:flex-col lg:border-r lg:border-border-subtle lg:bg-surface-elevated/60 lg:transition-[width] lg:duration-200 lg:ease-out ${
          isDesktopCollapsed ? "lg:w-sidebar-collapsed" : "lg:w-sidebar"
        }`}
      >
        <SidebarNavigationList
          activeItem={activeItem}
          compact={isDesktopCollapsed}
          onSelect={onSelectItem}
        />

        {!isDesktopCollapsed && userProfile ? (
          <Link
            href="/profile"
            onClick={() => onSelectItem("profile")}
            className="flex items-center gap-3 border-t border-border-subtle px-4 py-3 transition-colors hover:bg-surface-hover/60"
          >
            <div
              aria-hidden="true"
              className={`flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-gradient-to-br ${userProfile.avatarGradient} text-xs font-bold text-white`}
            >
              {userProfile.avatarInitials}
            </div>
            <div className="min-w-0">
              <p className="truncate text-xs font-semibold text-text-primary">
                {userProfile.displayName}
              </p>
              <p className="tabular-meta truncate text-[11px] text-text-muted">
                {userProfile.username}
              </p>
            </div>
          </Link>
        ) : null}
      </aside>

      {/* Mobile & Tablet Slide-over Backdrop */}
      <div
        aria-hidden="true"
        onClick={onCloseMobile}
        className={`fixed inset-0 z-40 bg-black/65 backdrop-blur-[2px] transition-opacity duration-200 lg:hidden ${
          isMobileOpen
            ? "pointer-events-auto opacity-100"
            : "pointer-events-none opacity-0"
        }`}
      />

      {/* Mobile & Tablet Slide-over Drawer */}
      <aside
        id={`${id}-mobile`}
        role="dialog"
        aria-modal="true"
        aria-label="Mobile navigation drawer"
        aria-hidden={!isMobileOpen}
        className={`fixed inset-y-0 left-0 z-50 flex w-sidebar max-w-[82vw] flex-col border-r border-border-subtle bg-surface-elevated shadow-2xl shadow-black/70 transition-[transform,visibility] duration-200 ease-out lg:hidden ${
          isMobileOpen
            ? "visible translate-x-0"
            : "invisible -translate-x-full pointer-events-none"
        }`}
      >
        <div className="flex h-navbar items-center justify-between border-b border-border-subtle px-4">
          <div className="flex items-center gap-2.5">
            <StreamSphereLogoMark size={28} />
            <span className="text-base font-semibold tracking-tight text-text-primary">
              Stream
              <span className="bg-gradient-to-r from-accent-primary to-accent-secondary bg-clip-text text-transparent">
                Sphere
              </span>
            </span>
          </div>
          <button
            ref={closeButtonRef}
            type="button"
            onClick={onCloseMobile}
            aria-label="Close navigation menu"
            className="inline-flex h-9 w-9 items-center justify-center rounded-full text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary"
          >
            <CloseIcon size={18} />
          </button>
        </div>

        <SidebarNavigationList
          activeItem={activeItem}
          compact={false}
          onSelect={handleMobileSelect}
        />

        <div className="border-t border-border-subtle px-4 py-3 text-xs text-text-muted">
          Press{" "}
          <kbd className="tabular-meta rounded bg-surface-card px-1.5 py-0.5 text-[11px] text-text-secondary">
            Esc
          </kbd>{" "}
          to close
        </div>
      </aside>
    </>
  );
}
